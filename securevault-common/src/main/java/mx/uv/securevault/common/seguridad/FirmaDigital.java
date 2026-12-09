package mx.uv.securevault.common.seguridad;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;

public final class FirmaDigital {

    public static final String ALGORITMO = "SHA256withRSA";
    private static final char SEPARADOR = '|';

    private FirmaDigital() {
    }

    public static byte[] firmar(byte[] datos, PrivateKey privada) {
        try {
            Signature s = Signature.getInstance(ALGORITMO);
            s.initSign(privada);
            s.update(datos);
            return s.sign();
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al firmar", e);
        }
    }

    public static boolean verificar(byte[] datos, byte[] firma, PublicKey publica) {
        try {
            Signature s = Signature.getInstance(ALGORITMO);
            s.initVerify(publica);
            s.update(datos);
            return s.verify(firma);
        } catch (SignatureException e) {
            return false;
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al verificar la firma", e);
        }
    }

    public static String firmarBase64(byte[] datos, PrivateKey privada) {
        return Codificacion.aBase64(firmar(datos, privada));
    }

    public static boolean verificarBase64(byte[] datos, String firmaBase64, PublicKey publica) {
        try {
            return verificar(datos, Codificacion.desdeBase64(firmaBase64), publica);
        } catch (CriptoException e) {
            return false;
        }
    }

    public static byte[] datosCanonicos(String... campos) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < campos.length; i++) {
            if (i > 0) {
                sb.append(SEPARADOR);
            }
            String c = campos[i] == null ? "" : campos[i];
            sb.append(c.replace("\\", "\\\\").replace("|", "\\|"));
        }
        return Codificacion.utf8(sb.toString());
    }
}
