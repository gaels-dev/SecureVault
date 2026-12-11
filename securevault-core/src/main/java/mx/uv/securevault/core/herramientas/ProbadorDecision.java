package mx.uv.securevault.core.herramientas;

import com.google.gson.JsonElement;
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
import mx.uv.securevault.core.ordenes.RevisionOrden;

public final class ProbadorDecision {

    private static final DateTimeFormatter FORMATO =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);

    private final Console consola = System.console();
    private final AutenticacionProxy proxy;

    private ProbadorDecision(AutenticacionProxy proxy) {
        this.proxy = proxy;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("Uso: ProbadorDecision ruta-a-cliente.properties");
            System.exit(1);
        }
        new ProbadorDecision(AutenticacionProxy.desdeEntorno()).ejecutar(Paths.get(args[0]));
    }

    private void ejecutar(Path propiedades) throws Exception {
        String modo = consola.readLine("1) Decisión y auditoría   2) Solo auditoría: ").trim();
        if (!"2".equals(modo)) {
            probarDecision(propiedades);
        }
        auditar();
    }

    private void probarDecision(Path propiedades) throws Exception {
        System.out.println("=== SUPERVISOR ===");
        JsonObject supervisor = iniciarSesion();
        String token = supervisor.get("token").getAsString();
        int idSupervisor = supervisor.get("idUsuario").getAsInt();
        PrivateKey llave = cargarLlave(propiedades, supervisor.get("usuario").getAsString());

        System.out.println("\n[1] Listar:\n" + enviar(TipoAccion.LISTAR_ORDENES, conToken(token)));
        int idOrden = Integer.parseInt(consola.readLine("\nidOrden a resolver: ").trim());
        String operacion = consola.readLine("Operación (APROBAR o RECHAZAR): ").trim().toUpperCase();
        String decision = "APROBAR".equals(operacion) ? "APROBADA" : "RECHAZADA";
        TipoAccion accion = "APROBAR".equals(operacion) ? TipoAccion.APROBAR_ORDEN : TipoAccion.RECHAZAR_ORDEN;

        JsonObject pedirDetalle = conToken(token);
        pedirDetalle.addProperty("idOrden", idOrden);
        JsonObject detalle = datos(enviar(TipoAccion.DETALLE_ORDEN, pedirDetalle));
        System.out.println("\n[2] Detalle: firmaOperadorValida=" + detalle.get("firmaOperadorValida")
                + " estado=" + detalle.get("estado"));
        byte[] firmaOperador = Base64.getDecoder().decode(detalle.get("firmaOperador").getAsString());

        String tokenMfa = solicitarMfa(token, idOrden, operacion, "[3]");
        String fechaFirmada = FORMATO.format(Instant.now());
        String cadena = RevisionOrden.cadenaDecision(idOrden, decision, firmaOperador, idSupervisor, fechaFirmada);
        String firma = Base64.getEncoder().encodeToString(
                FirmaDigital.firmar(cadena.getBytes(StandardCharsets.UTF_8), llave));
        String fechaAlterada = FORMATO.format(Instant.now().plusSeconds(60));
        System.out.println("\nPayload firmado: " + cadena);
        System.out.println("Payload alterado: " + cadena.replace(fechaFirmada, fechaAlterada));
        JsonObject alterada = decisionJson(token, idOrden, tokenMfa, consola.readLine("Código del correo: "),
                fechaAlterada, firma);
        System.out.println("[4] Decisión con payload alterado:\n" + enviar(accion, alterada));

        tokenMfa = solicitarMfa(token, idOrden, operacion, "[5]");
        fechaFirmada = FORMATO.format(Instant.now());
        cadena = RevisionOrden.cadenaDecision(idOrden, decision, firmaOperador, idSupervisor, fechaFirmada);
        firma = Base64.getEncoder().encodeToString(FirmaDigital.firmar(cadena.getBytes(StandardCharsets.UTF_8), llave));
        JsonObject correcta = decisionJson(token, idOrden, tokenMfa, consola.readLine("Código del correo: "),
                fechaFirmada, firma);
        System.out.println("[6] Decisión correcta:\n" + enviar(accion, correcta));

        JsonObject otra = conToken(token);
        otra.addProperty("idOrden", idOrden);
        otra.addProperty("operacion", operacion);
        System.out.println("\n[7] Pedir MFA para la misma orden:\n" + enviar(TipoAccion.SOLICITAR_MFA_OPERACION, otra));
    }

    private void auditar() throws Exception {
        System.out.println("\n=== OFICIAL DE SEGURIDAD ===");
        String tokenOficial = iniciarSesion().get("token").getAsString();
        JsonObject bitacora = datos(enviar(TipoAccion.CONSULTAR_BITACORA, conToken(tokenOficial)));
        System.out.println("\n[8] Consultar bitácora: " + bitacora.getAsJsonArray("registros").size() + " registros");

        JsonObject auditoria = datos(enviar(TipoAccion.EJECUTAR_AUDITORIA, conToken(tokenOficial)));
        System.out.println("\n[9] Auditoría:");
        imprimirFallas("Bitácora", auditoria, "registros", "id");
        imprimirFallas("Órdenes", auditoria, "ordenes", "idOrden");
    }

    private String solicitarMfa(String token, int idOrden, String operacion, String paso) throws Exception {
        JsonObject pedir = conToken(token);
        pedir.addProperty("idOrden", idOrden);
        pedir.addProperty("operacion", operacion);
        String respuesta = enviar(TipoAccion.SOLICITAR_MFA_OPERACION, pedir);
        System.out.println("\n" + paso + " Solicitar MFA:\n" + respuesta);
        return datos(respuesta).get("tokenMfa").getAsString();
    }

    private static JsonObject decisionJson(String token, int idOrden, String tokenMfa, String codigo,
            String fechaHora, String firma) {
        JsonObject d = conToken(token);
        d.addProperty("idOrden", idOrden);
        d.addProperty("tokenMfa", tokenMfa);
        d.addProperty("codigo", codigo);
        d.addProperty("fechaHora", fechaHora);
        d.addProperty("firma", firma);
        return d;
    }

    private static void imprimirFallas(String titulo, JsonObject auditoria, String lista, String campoId) {
        int total = 0;
        int fallas = 0;
        for (JsonElement e : auditoria.getAsJsonArray(lista)) {
            JsonObject o = e.getAsJsonObject();
            total++;
            if (!o.get("ok").getAsBoolean()) {
                fallas++;
                System.out.println("  FALLA " + titulo + " " + o.get(campoId) + ": " + o.get("motivo").getAsString());
            }
        }
        System.out.println("  " + titulo + ": " + total + " revisados, " + fallas + " con fallas");
    }

    private JsonObject iniciarSesion() throws Exception {
        JsonObject login = new JsonObject();
        login.addProperty("usuario", consola.readLine("Usuario: "));
        char[] contrasena = consola.readPassword("Contraseña: ");
        login.addProperty("contrasena", new String(contrasena));
        Arrays.fill(contrasena, ' ');
        JsonObject reto = datos(enviar(TipoAccion.LOGIN, login));

        JsonObject mfa = new JsonObject();
        mfa.addProperty("tokenMfa", reto.get("tokenMfa").getAsString());
        mfa.addProperty("codigo", consola.readLine("Código enviado a " + reto.get("correoOculto").getAsString() + ": "));
        return datos(enviar(TipoAccion.VERIFICAR_MFA, mfa));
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

    private String enviar(TipoAccion accion, JsonObject datos) throws Exception {
        MensajeRed mensaje = new MensajeRed(UUID.randomUUID().toString(), accion, datos);
        try (Socket core = ConexionLocal.conectar(ConexionLocal.PUERTO_CORE, 10_000)) {
            ConexionLocal.TRAMA_PROXY.escribir(core.getOutputStream(), proxy.firmar(JsonRed.escribir(mensaje)));
            return new String(ConexionLocal.TRAMA_JSON.leer(core.getInputStream()), StandardCharsets.UTF_8);
        }
    }
}
