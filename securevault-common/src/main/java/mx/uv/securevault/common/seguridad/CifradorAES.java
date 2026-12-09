package mx.uv.securevault.common.seguridad;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;


public final class CifradorAES {

    public static final String ALGORITMO = "AES";
    public static final String TRANSFORMACION = "AES/GCM/NoPadding";
    public static final int TAM_CLAVE_BITS = 256;
    public static final int TAM_IV_BYTES = 12;
    public static final int TAM_TAG_BITS = 128;

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private CifradorAES() {
    }

    public static SecretKey generarClave() {
        try {
            KeyGenerator kg = KeyGenerator.getInstance(ALGORITMO);
            kg.init(TAM_CLAVE_BITS, ALEATORIO);
            return kg.generateKey();
        } catch (GeneralSecurityException e) {
            throw new CriptoException("No se pudo generar la clave AES", e);
        }
    }

    public static SecretKey claveDesdeBytes(byte[] bytes) {
        if (bytes == null || (bytes.length != 16 && bytes.length != 24 && bytes.length != 32)) {
            throw new CriptoException("Longitud de clave AES inválida");
        }
        return new SecretKeySpec(bytes, ALGORITMO);
    }

    public static byte[] cifrar(byte[] claro, SecretKey clave) {
        try {
            byte[] iv = new byte[TAM_IV_BYTES];
            ALEATORIO.nextBytes(iv);
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(TAM_TAG_BITS, iv));
            byte[] cifrado = c.doFinal(claro);
            return ByteBuffer.allocate(iv.length + cifrado.length).put(iv).put(cifrado).array();
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al cifrar con AES", e);
        }
    }

    public static byte[] descifrar(byte[] ivYCifrado, SecretKey clave) {
        if (ivYCifrado == null || ivYCifrado.length < TAM_IV_BYTES + TAM_TAG_BITS / 8) {
            throw new CriptoException("Texto cifrado AES demasiado corto");
        }
        try {
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.DECRYPT_MODE, clave,
                    new GCMParameterSpec(TAM_TAG_BITS, ivYCifrado, 0, TAM_IV_BYTES));
            return c.doFinal(ivYCifrado, TAM_IV_BYTES, ivYCifrado.length - TAM_IV_BYTES);
        } catch (AEADBadTagException e) {
            throw new CriptoException("Integridad AES-GCM violada: el mensaje fue alterado o la clave no corresponde", e);
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al descifrar con AES", e);
        }
    }

    public static String cifrarTexto(String claro, SecretKey clave) {
        return Codificacion.aBase64(cifrar(Codificacion.utf8(claro), clave));
    }

    public static String descifrarTexto(String base64, SecretKey clave) {
        return Codificacion.desdeUtf8(descifrar(Codificacion.desdeBase64(base64), clave));
    }
}
