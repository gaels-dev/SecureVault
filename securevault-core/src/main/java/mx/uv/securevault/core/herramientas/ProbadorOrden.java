package mx.uv.securevault.core.herramientas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Console;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.PrivateKey;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import java.util.UUID;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.FirmaDigital;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;
import mx.uv.securevault.core.seguridad.VerificadorFirmas;

public final class ProbadorOrden {

    private static final DateTimeFormatter FORMATO =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final byte[] PNG_PRUEBA = {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 'p', 'r', 'u', 'e', 'b', 'a'
    };

    private final Console consola = System.console();
    private final AutenticacionProxy proxy;

    private ProbadorOrden(AutenticacionProxy proxy) {
        this.proxy = proxy;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("Uso: ProbadorOrden ruta-a-cliente.properties");
            System.exit(1);
        }
        new ProbadorOrden(AutenticacionProxy.desdeEntorno()).ejecutar(Paths.get(args[0]));
    }

    private void ejecutar(Path propiedades) throws Exception {
        System.out.println("=== OPERADOR ===");
        JsonObject operador = iniciarSesion();
        String token = operador.get("token").getAsString();
        int idOperador = operador.get("idUsuario").getAsInt();
        PrivateKey llave = cargarLlave(propiedades, operador.get("usuario").getAsString());

        JsonObject orden = armarOrden(idOperador, llave, token);
        String idSolicitud = UUID.randomUUID().toString();
        System.out.println("\n[1] Registrar:\n" + enviar(idSolicitud, TipoAccion.REGISTRAR_ORDEN, orden));
        System.out.println("\n[2] Reintento, mismo idSolicitud:\n"
                + enviar(idSolicitud, TipoAccion.REGISTRAR_ORDEN, orden));

        JsonObject alterada = orden.deepCopy();
        alterada.addProperty("monto", "9999.00");
        System.out.println("\n[3] Monto alterado después de firmar:\n"
                + enviar(nuevoId(), TipoAccion.REGISTRAR_ORDEN, alterada));
        System.out.println("\n[4] Operador intenta listar:\n"
                + enviar(nuevoId(), TipoAccion.LISTAR_ORDENES, conToken(token)));

        System.out.println("\n=== SUPERVISOR ===");
        String tokenSup = iniciarSesion().get("token").getAsString();
        System.out.println("\n[5] Listar:\n" + enviar(nuevoId(), TipoAccion.LISTAR_ORDENES, conToken(tokenSup)));

        JsonObject detalle = conToken(tokenSup);
        detalle.addProperty("idOrden", consola.readLine("\nidOrden para ver detalle: "));
        System.out.println("[6] Detalle:\n" + enviar(nuevoId(), TipoAccion.DETALLE_ORDEN, detalle));

        while (true) {
            String id = consola.readLine("\nidDocumento a descargar (vacío para salir): ");
            if (id == null || id.trim().isEmpty()) {
                break;
            }
            JsonObject descarga = conToken(tokenSup);
            descarga.addProperty("idDocumento", id.trim());
            System.out.println("[7] Descargar:\n" + enviar(nuevoId(), TipoAccion.DESCARGAR_DOCUMENTO, descarga));
        }
    }

    private JsonObject iniciarSesion() throws Exception {
        JsonObject login = new JsonObject();
        login.addProperty("usuario", consola.readLine("Usuario: "));
        char[] contrasena = consola.readPassword("Contraseña: ");
        login.addProperty("contrasena", new String(contrasena));
        Arrays.fill(contrasena, ' ');
        JsonObject reto = datos(enviar(nuevoId(), TipoAccion.LOGIN, login));

        JsonObject mfa = new JsonObject();
        mfa.addProperty("tokenMfa", reto.get("tokenMfa").getAsString());
        mfa.addProperty("codigo", consola.readLine("Código enviado a " + reto.get("correoOculto").getAsString() + ": "));
        return datos(enviar(nuevoId(), TipoAccion.VERIFICAR_MFA, mfa));
    }

    private PrivateKey cargarLlave(Path ruta, String usuario) throws Exception {
        Properties p = new Properties();
        try (InputStream entrada = Files.newInputStream(ruta)) {
            p.load(entrada);
        }
        char[] proteccion = consola.readPassword("Contraseña de la llave privada de " + usuario + ": ");
        byte[] pkcs8 = null;
        try {
            pkcs8 = ProtectorLlavePrivada.descifrar(
                    p.getProperty("usuario." + usuario + ".rsa.privada.cifrada"), proteccion, usuario);
            return CifradorRSA.privadaDesdeBytes(pkcs8);
        } finally {
            Arrays.fill(proteccion, ' ');
            if (pkcs8 != null) {
                Arrays.fill(pkcs8, (byte) 0);
            }
        }
    }

    private static JsonObject armarOrden(int idOperador, PrivateKey llave, String token) throws Exception {
        String monto = "1500.00";
        String beneficiario = "Proveedor Demo SA";
        String descripcion = "Pago de prueba";
        String fechaHora = FORMATO.format(Instant.now());
        String cadena = idOperador + "|" + monto + "|" + beneficiario + "|" + descripcion + "|"
                + fechaHora + "|" + VerificadorFirmas.sha256Hex(PNG_PRUEBA);
        System.out.println("Cadena firmada: " + cadena);

        JsonArray documentos = new JsonArray();
        documentos.add(Base64.getEncoder().encodeToString(PNG_PRUEBA));
        JsonObject orden = conToken(token);
        orden.addProperty("monto", monto);
        orden.addProperty("beneficiario", beneficiario);
        orden.addProperty("descripcion", descripcion);
        orden.addProperty("fechaHora", fechaHora);
        orden.addProperty("firma", Base64.getEncoder().encodeToString(
                FirmaDigital.firmar(cadena.getBytes(StandardCharsets.UTF_8), llave)));
        orden.add("documentos", documentos);
        return orden;
    }

    private static JsonObject conToken(String token) {
        JsonObject d = new JsonObject();
        d.addProperty("token", token);
        return d;
    }

    private static JsonObject datos(String respuesta) {
        JsonObject r = JsonParser.parseString(respuesta).getAsJsonObject();
        if (!r.get("ok").getAsBoolean()) {
            throw new IllegalStateException(respuesta);
        }
        return r.getAsJsonObject("datos");
    }

    private static String nuevoId() {
        return UUID.randomUUID().toString();
    }

    private String enviar(String idSolicitud, TipoAccion accion, JsonObject datos) throws Exception {
        MensajeRed mensaje = new MensajeRed(idSolicitud, accion, datos);
        try (Socket core = ConexionLocal.conectar(ConexionLocal.PUERTO_CORE, 10_000)) {
            ConexionLocal.TRAMA_PROXY.escribir(core.getOutputStream(), proxy.firmar(JsonRed.escribir(mensaje)));
            return new String(ConexionLocal.TRAMA_JSON.leer(core.getInputStream()), StandardCharsets.UTF_8);
        }
    }
}