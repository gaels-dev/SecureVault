package mx.uv.securevault.core.autenticacion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import mx.uv.securevault.core.config.Configuracion;

/**
 *
 * @author leslie
 */
public final class GestorTokens {

    public static final int VIGENCIA_SEGUNDOS = 1800;
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private final SecretKeySpec clave;

    public GestorTokens() {
        byte[] secreto = Base64.getDecoder().decode(
                Configuracion.secreto("SECUREVAULT_TOKEN_SECRETO_BASE64"));
        if (secreto.length < 32) {
            throw new IllegalStateException("El secreto de tokens debe tener al menos 32 bytes");
        }
        this.clave = new SecretKeySpec(secreto, "HmacSHA256");
    }

    public String emitir(int idUsuario, String usuario, String rol) {
        long ahora = System.currentTimeMillis() / 1000;
        JsonObject header = new JsonObject();
        header.addProperty("alg", "HS256");
        header.addProperty("typ", "JWT");
        JsonObject payload = new JsonObject();
        payload.addProperty("sub", idUsuario);
        payload.addProperty("usr", usuario);
        payload.addProperty("rol", rol);
        payload.addProperty("iat", ahora);
        payload.addProperty("exp", ahora + VIGENCIA_SEGUNDOS);
        payload.addProperty("jti", UUID.randomUUID().toString());

        String cuerpo = codificar(header.toString()) + "." + codificar(payload.toString());
        return cuerpo + "." + B64.encodeToString(firmar(cuerpo));
    }

    byte[] firmar(String cuerpo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(clave);
            return mac.doFinal(cuerpo.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo firmar el token", e);
        }
    }

    private static String codificar(String texto) {
        return B64.encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    public Sesion validar(String token) throws AutenticacionException {
        String[] partes = token.split("\\.", -1);
        if (partes.length != 3) {
            throw tokenInvalido();
        }
        byte[] recibida;
        JsonObject payload;
        try {
            recibida = Base64.getUrlDecoder().decode(partes[2]);
            if (!MessageDigest.isEqual(firmar(partes[0] + "." + partes[1]), recibida)) {
                throw tokenInvalido();
            }
            String json = new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8);
            payload = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            throw tokenInvalido();
        }
        long exp = payload.get("exp").getAsLong();
        if (System.currentTimeMillis() / 1000 >= exp) {
            throw new AutenticacionException("TOKEN_EXPIRADO", "La sesión expiró. Inicia sesión nuevamente");
        }
        return new Sesion(payload.get("sub").getAsInt(), payload.get("usr").getAsString(),
                payload.get("rol").getAsString(), payload.get("jti").getAsString(), exp);
    }

    private static AutenticacionException tokenInvalido() {
        return new AutenticacionException("TOKEN_INVALIDO", "Sesión no válida");
    }
}
