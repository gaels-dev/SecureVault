package mx.uv.securevault.consola.pruebas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.consola.SecurevaultConsola;

public final class PruebaCanalSeguro {

    private static final String CONTRASENA = "MiContrasenaSecreta#2026";
    private static final AtomicReference<String> ULTIMO_EN_CORE = new AtomicReference<>();
    private static int ok = 0;
    private static int fallos = 0;

    private PruebaCanalSeguro() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Prueba del canal seguro Cliente ↔ Proxy ===\n");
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

        KeyPair llavesProxy = CifradorRSA.generarParLlaves();
        ServerSocket core = iniciarCoreSimulado(hmacCore);
        Thread proxy = new Thread(() -> {
            try {
                SecurevaultConsola.escuchar(hmacProxy, llavesProxy.getPrivate());
            } catch (IOException e) {
                System.out.println("  No se pudo iniciar el proxy: " + e.getMessage());
            }
        }, "proxy");
        proxy.setDaemon(true);
        proxy.start();
        Thread.sleep(500);

        ClienteSeguro cliente = new ClienteSeguro(llavesProxy.getPublic());

        RespuestaRed ping = cliente.enviar(MensajeRed.ping());
        verificar("PING cifrado llega al Core y regresa", ping.isOk()
                && "Servidor disponible".equals(ping.getDatos().get("mensaje").getAsString()));
        pausa();

        MensajeRed login = login();
        RespuestaRed r = cliente.enviar(login);
        String enCore = ULTIMO_EN_CORE.get();
        verificar("LOGIN llega al Core descifrado y completo", r.isOk()
                && enCore != null && enCore.contains("\"contrasena\":\"" + CONTRASENA + "\""));
        pausa();

        CanalSeguro.Sobre sobre = CanalSeguro.cifrarPeticion(JsonRed.escribir(login()), llavesProxy.getPublic());
        String enRed = new String(sobre.getTrama(), StandardCharsets.UTF_8);
        System.out.println("  Lo que viaja por la red: " + enRed.substring(0, 90) + "...");
        verificar("La contraseña no aparece en la red (ni en claro ni en Base64)",
                !enRed.contains(CONTRASENA) && !enRed.contains(Base64.getEncoder().encodeToString(JsonRed.escribir(login()))));

        byte[] respuestaCruda = enviarCrudo(sobre.getTrama());
        String respuestaEnRed = respuestaCruda == null ? "" : new String(respuestaCruda, StandardCharsets.UTF_8);
        verificar("La respuesta viaja cifrada (no se ve el texto del Core)",
                respuestaCruda != null && !respuestaEnRed.contains("recibido"));
        verificar("El cliente sí puede descifrar la respuesta", respuestaCruda != null
                && new String(CanalSeguro.descifrarRespuesta(respuestaCruda, sobre.getClave()), StandardCharsets.UTF_8).contains("recibido"));
        pausa();

        verificar("Reenviar la misma petición capturada es rechazado", enviarCrudo(sobre.getTrama()) == null);
        pausa();

        JsonObject alterada = JsonParser.parseString(new String(
                CanalSeguro.cifrarPeticion(JsonRed.escribir(MensajeRed.ping()), llavesProxy.getPublic()).getTrama(),
                StandardCharsets.UTF_8)).getAsJsonObject();
        byte[] datos = Base64.getDecoder().decode(alterada.get("datosCifrados").getAsString());
        datos[20] ^= 0x01;
        alterada.addProperty("datosCifrados", Base64.getEncoder().encodeToString(datos));
        verificar("Una petición alterada es rechazada", enviarCrudo(alterada.toString().getBytes(StandardCharsets.UTF_8)) == null);
        pausa();

        byte[] otraLlave = CanalSeguro.cifrarPeticion(JsonRed.escribir(MensajeRed.ping()),
                CifradorRSA.generarParLlaves().getPublic()).getTrama();
        verificar("Una petición cifrada con otra llave pública es rechazada", enviarCrudo(otraLlave) == null);
        pausa();


        verificar("Un mensaje sin cifrar es rechazado", enviarCrudo(JsonRed.escribir(MensajeRed.ping())) == null);

        try {
            new ControlRepeticiones(CanalSeguro.VENTANA_MS).verificar(System.currentTimeMillis() - 60_000, "abc");
            verificar("Una petición de hace 60 s es rechazada", false);
        } catch (IOException e) {
            verificar("Una petición de hace 60 s es rechazada → \"" + e.getMessage() + "\"", true);
        }
        pausa();

        core.close();
        Thread.sleep(200);
        RespuestaRed caido = cliente.enviar(MensajeRed.ping());
        verificar("Con el Core caído, el cliente recibe CORE_NO_DISPONIBLE (cifrado)",
                !caido.isOk() && "CORE_NO_DISPONIBLE".equals(caido.getError().getCodigo()));

        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    private static MensajeRed login() {
        JsonObject datos = new JsonObject();
        datos.addProperty("usuario", "operador1");
        datos.addProperty("contrasena", CONTRASENA);
        return new MensajeRed(UUID.randomUUID().toString(), TipoAccion.LOGIN, datos);
    }

    private static ServerSocket iniciarCoreSimulado(AutenticacionProxy hmac) throws IOException {
        ServerSocket ss = ConexionLocal.escuchar(ConexionLocal.PUERTO_CORE);
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try (Socket s = ss.accept()) {
                    byte[] json = hmac.verificar(ConexionLocal.TRAMA_PROXY.leer(s.getInputStream()));
                    ULTIMO_EN_CORE.set(new String(json, StandardCharsets.UTF_8));
                    MensajeRed m = JsonRed.leer(json);
                    JsonObject d = new JsonObject();
                    d.addProperty("mensaje", m.getAccion() == TipoAccion.PING ? "Servidor disponible" : "recibido " + m.getAccion());
                    ConexionLocal.TRAMA_JSON.escribir(s.getOutputStream(), JsonRed.escribir(RespuestaRed.exito(m, d)));
                } catch (SocketException e) {
                    return;
                } catch (IOException e) {
                    System.out.println("  Core simulado rechazó: " + e.getMessage());
                }
            }
        }, "core-simulado");
        t.setDaemon(true);
        t.start();
        return ss;
    }

    private static byte[] enviarCrudo(byte[] trama) {
        try (Socket s = ConexionLocal.conectar(ConexionLocal.PUERTO_PROXY, 5000)) {
            CanalSeguro.TRAMA.escribir(s.getOutputStream(), trama);
            return CanalSeguro.TRAMA.leer(s.getInputStream());
        } catch (IOException e) {
            return null;
        }
    }

    private static void pausa() throws InterruptedException {
        Thread.sleep(150);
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
