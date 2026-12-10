package mx.uv.securevault.common.pruebas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import mx.uv.securevault.common.red.AutenticacionProxy;

/**
 * Pruebas "hardcodeadas" del HMAC Proxy → Core con marca de tiempo y nonce.
 * Imprime OK / FALLO.
 *
 * Necesita las mismas variables de entorno que el Proxy y el Core:
 * SECUREVAULT_ACCESS_KEY_ID y SECUREVAULT_PSK_BASE64.
 */
public final class PruebaAutenticacionProxy {

    private static int ok = 0;
    private static int fallos = 0;

    private PruebaAutenticacionProxy() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Pruebas de AutenticacionProxy (HMAC + marca de tiempo + nonce) ===\n");
        AutenticacionProxy proxy;
        AutenticacionProxy core;
        try {
            proxy = AutenticacionProxy.desdeEntorno();
            core = AutenticacionProxy.desdeEntorno(); // instancia aparte, como en el Core real
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
            System.exit(1);
            return;
        }

        byte[] peticion = "{\"accion\":\"PING\"}".getBytes(StandardCharsets.UTF_8);
        byte[] sobre = proxy.firmar(peticion);
        System.out.println("  Sobre: " + new String(sobre, StandardCharsets.UTF_8) + "\n");

        verificar("Un mensaje válido del Proxy es aceptado",
                Arrays.equals(peticion, core.verificar(sobre)));
        rechazado("El mismo mensaje enviado otra vez es rechazado (repetición)", core, sobre, "repetido");

        rechazado("Cambiar la marca de tiempo invalida la firma",
                core, modificar(proxy.firmar(peticion), "marcaTiempo", System.currentTimeMillis() + 5_000), "autenticaci");
        rechazado("Cambiar el nonce invalida la firma",
                core, modificar(proxy.firmar(peticion), "nonce", "AAAAAAAAAAAAAAAAAAAAAA=="), "autenticaci");
        rechazado("Cambiar el contenido invalida la firma",
                core, modificar(proxy.firmar(peticion), "contenidoBase64",
                        Base64.getEncoder().encodeToString("{\"accion\":\"OTRA\"}".getBytes(StandardCharsets.UTF_8))),
                "autenticaci");

        JsonObject conExtra = JsonParser.parseString(new String(proxy.firmar(peticion), StandardCharsets.UTF_8)).getAsJsonObject();
        conExtra.addProperty("extra", "x");
        rechazado("Un sobre con campos de más es rechazado",
                core, conExtra.toString().getBytes(StandardCharsets.UTF_8), "autenticaci");

        boolean todos = true;
        for (int i = 0; i < 20; i++) {
            todos &= Arrays.equals(peticion, core.verificar(proxy.firmar(peticion)));
        }
        verificar("20 mensajes distintos seguidos son aceptados (nonces únicos)", todos);

        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    private static byte[] modificar(byte[] sobre, String campo, Object valor) {
        JsonObject o = JsonParser.parseString(new String(sobre, StandardCharsets.UTF_8)).getAsJsonObject();
        if (valor instanceof Number) {
            o.addProperty(campo, (Number) valor);
        } else {
            o.addProperty(campo, valor.toString());
        }
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void rechazado(String descripcion, AutenticacionProxy core, byte[] sobre, String motivoEsperado) {
        try {
            core.verificar(sobre);
            verificar(descripcion + " (fue aceptado)", false);
        } catch (IOException e) {
            boolean motivo = e.getMessage() != null && e.getMessage().contains(motivoEsperado);
            verificar(descripcion + " → \"" + e.getMessage() + "\"", motivo);
        }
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
