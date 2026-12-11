package mx.uv.securevault.consola.pruebas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.consola.SecurevaultConsola;
import mx.uv.securevault.consola.config.ConfiguracionProxy;

/**
 * Prueba "hardcodeada" de los límites de trama (acuerdo P-16). Imprime OK / FALLO.
 *
 * Requiere SECUREVAULT_ACCESS_KEY_ID y SECUREVAULT_PSK_BASE64 (como el Proxy).
 * Usa los puertos 15060 y 15061: no toca el proxy ni el Core reales.
 */
public final class PruebaTramasGrandes {

    private static final int MIB = 1024 * 1024;
    private static volatile String hashEnCore;
    private static int ok = 0;
    private static int fallos = 0;

    private PruebaTramasGrandes() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Prueba de tramas grandes (P-16) ===\n");
        System.out.printf("  JSON máximo:          %,d bytes (12 MiB)%n", ConexionLocal.MAX_JSON_BYTES);
        System.out.printf("  Sobre Proxy → Core:   %,d bytes (16 MiB + 4 KiB)%n", ConexionLocal.MAX_SOBRE_PROXY_BYTES);
        System.out.printf("  Trama Cliente ↔ Proxy: %,d bytes (~%.1f MiB)%n%n",
                CanalSeguro.MAX_TRAMA_BYTES, CanalSeguro.MAX_TRAMA_BYTES / (double) MIB);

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
        Files.write(archivo, ("proxy.escucha.puerto=15060\ncore.puerto=15061\n").getBytes(StandardCharsets.UTF_8));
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

        // 1. Orden con 5 documentos de 1 MiB
        JsonObject orden = new JsonObject();
        orden.addProperty("monto", "15000.00");
        JsonArray documentos = new JsonArray();
        for (int i = 1; i <= 5; i++) {
            byte[] doc = new byte[MIB];
            Arrays.fill(doc, (byte) i);
            JsonObject d = new JsonObject();
            d.addProperty("nombre", "respaldo" + i + ".pdf");
            d.addProperty("contenidoBase64", Base64.getEncoder().encodeToString(doc));
            documentos.add(d);
        }
        orden.add("documentos", documentos);
        MensajeRed conDocumentos = new MensajeRed(UUID.randomUUID().toString(), TipoAccion.LOGIN, orden);
        byte[] json = JsonRed.escribir(conDocumentos);
        System.out.printf("  Orden con 5 documentos de 1 MiB: JSON de %,d bytes%n", json.length);
        RespuestaRed r = enviar(config, llaves, conDocumentos);
        verificar("Orden con 5 documentos de 1 MiB llega íntegra al Core y regresa",
                r != null && r.isOk() && HashSHA256.calcularHex(json).equals(hashEnCore));
        pausa();

        // 2. JSON exactamente en el límite
        MensajeRed limite = mensajeDeTamano(ConexionLocal.MAX_JSON_BYTES);
        verificar("JSON de exactamente 12 MiB pasa", enviar(config, llaves, limite) != null);
        pausa();

        // 3. Un byte más del límite
        MensajeRed excedido = mensajeDeTamano(ConexionLocal.MAX_JSON_BYTES + 1);
        verificar("JSON de 12 MiB + 1 byte es rechazado por el Proxy", enviar(config, llaves, excedido) == null);
        pausa();

        // 4. Respuesta grande del Core (como un listado con muchas órdenes)
        JsonObject pide = new JsonObject();
        pide.addProperty("respuestaBytes", 3 * MIB);
        RespuestaRed grande = enviar(config, llaves, new MensajeRed(UUID.randomUUID().toString(), TipoAccion.PING, pide));
        verificar("Respuesta de 3 MiB del Core llega cifrada al cliente",
                grande != null && grande.isOk() && grande.getDatos().get("relleno").getAsString().length() == 3 * MIB);
        pausa();

        // 5. Trama que anuncia más del máximo
        boolean cerro;
        try (Socket s = ConexionLocal.conectar(config.getEscuchaHost(), config.getEscuchaPuerto(), 5000)) {
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeInt(CanalSeguro.MAX_TRAMA_BYTES + 1);
            out.flush();
            cerro = s.getInputStream().read() == -1;
        } catch (IOException e) {
            cerro = true;
        }
        verificar("Una trama que anuncia más del máximo se rechaza sin reservar memoria", cerro);

        core.close();
        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    /** Arma un LOGIN cuyo JSON mide exactamente {@code bytes}. */
    private static MensajeRed mensajeDeTamano(int bytes) {
        String id = UUID.randomUUID().toString();
        JsonObject vacio = new JsonObject();
        vacio.addProperty("relleno", "");
        int base = JsonRed.escribir(new MensajeRed(id, TipoAccion.LOGIN, vacio)).length;
        char[] relleno = new char[bytes - base];
        Arrays.fill(relleno, 'x');
        JsonObject datos = new JsonObject();
        datos.addProperty("relleno", new String(relleno));
        MensajeRed m = new MensajeRed(id, TipoAccion.LOGIN, datos);
        if (JsonRed.escribir(m).length != bytes) {
            throw new IllegalStateException("No se pudo armar el mensaje del tamaño pedido");
        }
        return m;
    }

    /** Envía por el canal cifrado. Devuelve la respuesta, o null si el Proxy cerró la conexión. */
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
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try (Socket s = ss.accept()) {
                    byte[] json = hmac.verificar(ConexionLocal.TRAMA_PROXY.leer(s.getInputStream()));
                    hashEnCore = HashSHA256.calcularHex(json);
                    MensajeRed m = JsonRed.leer(json);
                    JsonObject d = new JsonObject();
                    if (m.getDatos().has("respuestaBytes")) {
                        char[] relleno = new char[m.getDatos().get("respuestaBytes").getAsInt()];
                        Arrays.fill(relleno, 'r');
                        d.addProperty("relleno", new String(relleno));
                    } else {
                        d.addProperty("recibidoBytes", json.length);
                    }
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
