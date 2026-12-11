package mx.uv.securevault.core.seguridad;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 *
 * @author leslie
 */
public final class VerificadorFirmas {

    private VerificadorFirmas() {
    }

    public static String sha256Hex(byte[] datos) throws GeneralSecurityException {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(datos);
        StringBuilder sb = new StringBuilder();
        for (byte b : h) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    public static PublicKey llavePublica(String texto) throws GeneralSecurityException {
        if (texto == null) {
            throw new GeneralSecurityException("Usuario sin llave pública");
        }
        String limpio = texto.replaceAll("-----[^-]+-----", "").replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(limpio)));
    }

    public static boolean firmaValida(PublicKey llave, String cadena, byte[] firma) {
        try {
            Signature v = Signature.getInstance("SHA256withRSA");
            v.initVerify(llave);
            v.update(cadena.getBytes(StandardCharsets.UTF_8));
            return v.verify(firma);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

}
