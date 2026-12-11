package mx.uv.securevault.core.seguridad;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 *
 * @author leslie
 */
public final class CifradoBD {

    private static final int TAM_IV = 12;
    private static final int TAM_TAG = 128;
    private final SecretKeySpec llave;
    private final SecureRandom aleatorio = new SecureRandom();

    public CifradoBD(byte[] llaveMaestra) {
        if (llaveMaestra.length != 32) {
            throw new IllegalArgumentException("La llave maestra debe medir 32 bytes");
        }
        this.llave = new SecretKeySpec(llaveMaestra, "AES");
    }

    public byte[] cifrar(byte[] datos, String campo) throws GeneralSecurityException {
        byte[] iv = new byte[TAM_IV];
        aleatorio.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, llave, new GCMParameterSpec(TAM_TAG, iv));
        c.updateAAD(campo.getBytes(StandardCharsets.UTF_8));
        byte[] cifrado = c.doFinal(datos);
        byte[] resultado = new byte[TAM_IV + cifrado.length];
        System.arraycopy(iv, 0, resultado, 0, TAM_IV);
        System.arraycopy(cifrado, 0, resultado, TAM_IV, cifrado.length);
        return resultado;
    }

    public byte[] descifrar(byte[] guardado, String campo) throws GeneralSecurityException {
        if (guardado == null || guardado.length < TAM_IV + TAM_TAG / 8) {
            throw new AEADBadTagException("Dato cifrado de " + campo + " alterado");
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, llave, new GCMParameterSpec(TAM_TAG, guardado, 0, TAM_IV));
        c.updateAAD(campo.getBytes(StandardCharsets.UTF_8));
        return c.doFinal(guardado, TAM_IV, guardado.length - TAM_IV);
    }

    public byte[] cifrarTexto(String texto, String campo) throws GeneralSecurityException {
        return cifrar(texto.getBytes(StandardCharsets.UTF_8), campo);
    }

    public String descifrarTexto(byte[] guardado, String campo) throws GeneralSecurityException {
        return new String(descifrar(guardado, campo), StandardCharsets.UTF_8);
    }
}
