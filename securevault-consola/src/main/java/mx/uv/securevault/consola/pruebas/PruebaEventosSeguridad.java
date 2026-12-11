package mx.uv.securevault.consola.pruebas;

import com.google.gson.JsonObject;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.consola.SecurevaultConsola;
import mx.uv.securevault.consola.config.ConfiguracionProxy;

public final class PruebaEventosSeguridad {

    private static final List<JsonObject> EVENTOS = new CopyOnWriteArrayList<>();
    private static int ok = 0;
    private static int fallos = 0;

    private PruebaEventosSeguridad() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Prueba de eventos de seguridad del Proxy ===\n");
        AutenticacionProxy hmacProxy;
        AutenticacionProxy hmacCore;
        try {
            hmacProxy = AutenticacionProxy.desdeEntorno();
            hmacCore = AutenticacionProxy.desdeEntorno();
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
            System.exit(1);
            return;
        }
        Path archivo = Files.createTempFile("sv-proxy", ".properties");
        Files.write(archivo, "proxy.escucha.puerto=15080\ncore.puerto=15081\n".getBytes(StandardCharsets.UTF_8));
        ConfiguracionProxy config = ConfiguracionProxy.cargar(archivo);
        Files.delete(archivo);
        KeyPair llaves = CifradorRSA.generarParLlaves();

        ServerSocket core = iniciarCoreSimulado(config, hmacCore);
        Thread proxy = new Thread(() -> {
            try {
                SecurevaultConsola.escuchar(config, hmacProxy, llaves.getPrivate());
            } catch (IOException e) {
                System.out.println("  No se pudo iniciar el proxy: " + e.getMessage());
            }
        }, "proxy");
        proxy.setDaemon(true);
        proxy.start();
        Thread.sleep(500);

        RespuestaRed ping = enviar(config, llaves, MensajeRed.ping());
        verificar("Una petición normal pasa y no genera eventos", ping != null && ping.isOk() && EVENTOS.isEmpty());
        pausa();

        JsonObject falso = new JsonObject();
        falso.addProperty("tipo", "PING_DE_LA_MUERTE");
        falso.addProperty("origen", "10.9.9.9");
        falso.addProperty("detalle", "EVENTO FALSO DEL CLIENTE");
        long inicioCanal = System.currentTimeMillis();
        RespuestaRed bloqueado = enviar(config, llaves,
                new MensajeRed(UUID.randomUUID().toString(), TipoAccion.EVENTO_SEGURIDAD, falso));
        verificar("Un cliente que envía EVENTO_SEGURIDAD recibe ACCION_NO_PERMITIDA",
                bloqueado != null && !bloqueado.isOk() && "ACCION_NO_PERMITIDA".equals(bloqueado.getError().getCodigo()));
        JsonObject canal = esperarEvento("CANAL_INVALIDO", 1);
        verificar("El Proxy reporta el intento a Core como CANAL_INVALIDO",
                canal != null && canal.get("detalle").getAsString().contains("EVENTO_SEGURIDAD")
                && "127.0.0.1".equals(canal.get("origen").getAsString()));
        verificar("El evento falso del cliente nunca llega a Core", noLlego("EVENTO FALSO"));
        pausa();

        boolean cerro = enviarCabecera(config, CanalSeguro.MAX_TRAMA_BYTES + 1);
        JsonObject ping2 = esperarEvento("PING_DE_LA_MUERTE", 1);
        verificar("Una trama gigante se rechaza y se reporta como PING_DE_LA_MUERTE", cerro && ping2 != null);
        pausa();

        byte[] accionInventada = "{\"version\":1,\"idSolicitud\":\"x\",\"accion\":\"BORRAR_TODO\",\"datos\":{}}"
                .getBytes(StandardCharsets.UTF_8);
        boolean rechazada = enviarCrudo(config, CanalSeguro.cifrarPeticion(accionInventada, llaves.getPublic()).getTrama());
        verificar("Una acción que no existe se rechaza y se reporta como TRAMA_INVALIDA",
                rechazada && esperarEvento("TRAMA_INVALIDA", 1) != null);
        pausa();

        for (int i = 0; i < 3; i++) {
            enviarCrudo(config, JsonRed.escribir(MensajeRed.ping()));
            pausa();
        }
        Thread.sleep(500);
        verificar("3 mensajes sin cifrar en menos de 10 s se agrupan (no inundan la bitácora)",
                contar("CANAL_INVALIDO") == 1);

        List<Socket> inundacion = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            inundacion.add(ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 500));
        }
        JsonObject exceso = esperarEvento("EXCESO_PETICIONES", 1);
        Thread.sleep(300);
        verificar("15 conexiones de golpe se reportan como UN solo EXCESO_PETICIONES",
                exceso != null && contar("EXCESO_PETICIONES") == 1);
        for (Socket s : inundacion) {
            s.close();
        }

        long espera = 10_500 - (System.currentTimeMillis() - inicioCanal);
        System.out.println("  (esperando " + Math.max(0, espera) / 1000 + " s a que termine la ventana de 10 s)");
        Thread.sleep(Math.max(0, espera));
        enviarCrudo(config, JsonRed.escribir(MensajeRed.ping()));
        JsonObject resumen = esperarEvento("CANAL_INVALIDO", 2);
        System.out.println("  Detalle recibido por Core: " + (resumen == null ? "-" : resumen.get("detalle").getAsString()));
        verificar("Pasada la ventana, el siguiente aviso dice cuántos se agruparon",
                resumen != null && resumen.get("detalle").getAsString().contains("+3 similares"));

        core.close();
        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    private static JsonObject esperarEvento(String tipo, int numero) throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            int n = 0;
            for (JsonObject e : EVENTOS) {
                if (tipo.equals(e.get("tipo").getAsString()) && ++n == numero) {
                    return e;
                }
            }
            Thread.sleep(50);
        }
        return null;
    }

    private static int contar(String tipo) {
        int n = 0;
        for (JsonObject e : EVENTOS) {
            if (tipo.equals(e.get("tipo").getAsString())) {
                n++;
            }
        }
        return n;
    }

    private static boolean noLlego(String texto) {
        for (JsonObject e : EVENTOS) {
            if (e.toString().contains(texto)) {
                return false;
            }
        }
        return true;
    }

    private static RespuestaRed enviar(ConfiguracionProxy config, KeyPair llaves, MensajeRed peticion) {
        CanalSeguro.Sobre sobre = CanalSeguro.cifrarPeticion(JsonRed.escribir(peticion), llaves.getPublic());
        try (Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 5000)) {
            CanalSeguro.TRAMA.escribir(s.getOutputStream(), sobre.getTrama());
            byte[] cifrada = CanalSeguro.TRAMA.leer(s.getInputStream());
            return JsonRed.leerRespuesta(CanalSeguro.descifrarRespuesta(cifrada, sobre.getClave()), peticion);
        } catch (IOException e) {
            return null;
        }
    }

    private static boolean enviarCrudo(ConfiguracionProxy config, byte[] trama) {
        try (Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 5000)) {
            CanalSeguro.TRAMA.escribir(s.getOutputStream(), trama);
            return s.getInputStream().read() == -1;
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean enviarCabecera(ConfiguracionProxy config, int longitud) {
        try (Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 5000)) {
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeInt(longitud);
            out.flush();
            return s.getInputStream().read() == -1;
        } catch (IOException e) {
            return true;
        }
    }

    private static ServerSocket iniciarCoreSimulado(ConfiguracionProxy config, AutenticacionProxy hmac) throws IOException {
        ServerSocket ss = ConexionLocal.escuchar(config.getCoreHost(), config.getCorePuerto());
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try (Socket s = ss.accept()) {
                    MensajeRed m = JsonRed.leer(hmac.verificar(ConexionLocal.TRAMA_PROXY.leer(s.getInputStream())));
                    if (m.getAccion() == TipoAccion.EVENTO_SEGURIDAD) {
                        EVENTOS.add(m.getDatos());
                        System.out.println("  Core recibió: " + m.getDatos().get("tipo").getAsString());
                    }
                    JsonObject d = new JsonObject();
                    d.addProperty("mensaje", "Servidor disponible");
                    ConexionLocal.TRAMA_JSON.escribir(s.getOutputStream(), JsonRed.escribir(RespuestaRed.exito(m, d)));
                } catch (IOException e) {
                    if (ss.isClosed()) {
                        return;
                    }
                }
            }
        }, "core-simulado");
        t.setDaemon(true);
        t.start();
        return ss;
    }

    private static void pausa() throws InterruptedException {
        Thread.sleep(200);
    }

    private static void verificar(String descripcion, boolean condicion) {
        if (condicion) {
            ok++;
            System.out.println("  [OK]    " + descripcion);
        } else {
            fallos++;
            System.out.println("  [FALLO] " + descripcion);
        }
    }
}
