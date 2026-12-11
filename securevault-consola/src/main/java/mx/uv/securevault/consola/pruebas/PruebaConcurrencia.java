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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.consola.LimitadorConexiones;
import mx.uv.securevault.consola.SecurevaultConsola;
import mx.uv.securevault.consola.config.ConfiguracionProxy;

public final class PruebaConcurrencia {

    private static final long DEMORA_LOGIN_MS = 2000;
    private static int ok = 0;
    private static int fallos = 0;

    private PruebaConcurrencia() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Prueba de hilos y límites por IP del Proxy ===\n");
        probarLimitador();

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
        Files.write(archivo, "proxy.escucha.puerto=15070\ncore.puerto=15071\n".getBytes(StandardCharsets.UTF_8));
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
        ExecutorService clientes = Executors.newFixedThreadPool(8);

        System.out.println("\n[Proxy real]");
        Future<RespuestaRed> lento = clientes.submit(() -> enviar(config, llaves, mensaje(TipoAccion.LOGIN, "lento")));
        Thread.sleep(300);
        long t0 = System.currentTimeMillis();
        RespuestaRed rapido = enviar(config, llaves, mensaje(TipoAccion.PING, "rapido"));
        long ms = System.currentTimeMillis() - t0;
        System.out.println("  PING respondido en " + ms + " ms mientras el LOGIN sigue esperando a Core");
        verificar("Un LOGIN lento (2 s) no bloquea a otro cliente", rapido != null && rapido.isOk() && ms < 1000);
        verificar("El LOGIN lento también termina bien", lento.get().isOk());
        Thread.sleep(1100);

        List<Future<Boolean>> resultados = new ArrayList<>();
        t0 = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            final String marca = "cliente-" + i;
            resultados.add(clientes.submit((Callable<Boolean>) () -> {
                RespuestaRed r = enviar(config, llaves, mensaje(TipoAccion.LOGIN, marca));
                return r != null && r.isOk() && marca.equals(r.getDatos().get("eco").getAsString());
            }));
        }
        boolean todos = true;
        for (Future<Boolean> f : resultados) {
            todos &= f.get();
        }
        ms = System.currentTimeMillis() - t0;
        System.out.println("  4 LOGIN de 2 s cada uno atendidos en " + ms + " ms en total");
        verificar("4 clientes a la vez reciben cada uno su propia respuesta", todos);
        verificar("Se atienden en paralelo (≈2 s en total, no 8 s)", ms < 4000);
        Thread.sleep(1100);

        Socket lentoAProposito = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 5000);
        DataOutputStream out = new DataOutputStream(lentoAProposito.getOutputStream());
        out.writeInt(1000);
        out.flush();
        RespuestaRed mientras = enviar(config, llaves, mensaje(TipoAccion.PING, "x"));
        verificar("Mientras un cliente envía muy lento, los demás siguen siendo atendidos",
                mientras != null && mientras.isOk());
        lentoAProposito.setSoTimeout(5000);
        boolean cerrada;
        try {
            cerrada = lentoAProposito.getInputStream().read() == -1;
        } catch (IOException e) {
            cerrada = true;
        }
        verificar("El Proxy corta al cliente que dejó de enviar", cerrada);
        lentoAProposito.close();
        Thread.sleep(1100);

        int aceptadas = 0;
        int rechazadas = 0;
        List<Socket> abiertas = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 800);
            abiertas.add(s);
        }
        Thread.sleep(300);
        for (Socket s : abiertas) {
            s.setSoTimeout(50);
            try {
                if (s.getInputStream().read() == -1) {
                    rechazadas++;
                } else {
                    aceptadas++;
                }
            } catch (IOException e) {
                aceptadas++;
            }
            s.close();
        }
        System.out.println("  15 conexiones al mismo tiempo desde una IP: " + aceptadas + " atendidas, "
                + rechazadas + " rechazadas");
        verificar("Una IP no puede tener más de 4 conexiones abiertas a la vez", aceptadas == 4 && rechazadas == 11);

        core.close();
        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    private static void probarLimitador() {
        System.out.println("[LimitadorConexiones]");
        LimitadorConexiones l = new LimitadorConexiones(10, 100);
        int admitidas = 0;
        for (int i = 0; i < 11; i++) {
            if (l.admitir("10.0.0.1")) {
                admitidas++;
                l.liberar("10.0.0.1");
            }
        }
        verificar("Una IP: 10 conexiones por segundo pasan y la 11.ª se rechaza", admitidas == 10);
        verificar("Otra IP no se ve afectada por la primera (límite por IP, no global)", l.admitir("10.0.0.2"));

        LimitadorConexiones s = new LimitadorConexiones(100, 4);
        for (int i = 0; i < 4; i++) {
            s.admitir("10.0.0.3");
        }
        verificar("Una IP con 4 conexiones abiertas no puede abrir la 5.ª", !s.admitir("10.0.0.3"));
        s.liberar("10.0.0.3");
        verificar("Al cerrar una, puede abrir otra", s.admitir("10.0.0.3"));
    }

    private static MensajeRed mensaje(TipoAccion accion, String marca) {
        JsonObject datos = new JsonObject();
        datos.addProperty("marca", marca);
        return new MensajeRed(UUID.randomUUID().toString(), accion, datos);
    }

    private static RespuestaRed enviar(ConfiguracionProxy config, KeyPair llaves, MensajeRed peticion) {
        CanalSeguro.Sobre sobre = CanalSeguro.cifrarPeticion(JsonRed.escribir(peticion), llaves.getPublic());
        try (Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 15_000)) {
            CanalSeguro.TRAMA.escribir(s.getOutputStream(), sobre.getTrama());
            byte[] cifrada = CanalSeguro.TRAMA.leer(s.getInputStream());
            return JsonRed.leerRespuesta(CanalSeguro.descifrarRespuesta(cifrada, sobre.getClave()), peticion);
        } catch (IOException e) {
            return null;
        }
    }

    private static ServerSocket iniciarCoreSimulado(ConfiguracionProxy config, AutenticacionProxy hmac) throws IOException {
        ServerSocket ss = ConexionLocal.escuchar(config.getCoreHost(), config.getCorePuerto());
        ExecutorService atencion = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "core-simulado");
            t.setDaemon(true);
            return t;
        });
        Thread aceptador = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket s = ss.accept();
                    atencion.execute(() -> {
                        try (Socket c = s) {
                            MensajeRed m = JsonRed.leer(hmac.verificar(ConexionLocal.TRAMA_PROXY.leer(c.getInputStream())));
                            if (m.getAccion() == TipoAccion.LOGIN) {
                                Thread.sleep(DEMORA_LOGIN_MS);
                            }
                            JsonObject d = new JsonObject();
                            d.addProperty("eco", m.getDatos().get("marca").getAsString());
                            ConexionLocal.TRAMA_JSON.escribir(c.getOutputStream(), JsonRed.escribir(RespuestaRed.exito(m, d)));
                        } catch (IOException | InterruptedException e) {

                        }
                    });
                } catch (IOException e) {
                    return;
                }
            }
        }, "core-aceptador");
        aceptador.setDaemon(true);
        aceptador.start();
        return ss;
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
