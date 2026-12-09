package mx.uv.securevault.common.seguridad;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class Codificacion {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private Codificacion() {
    }

    public static String aBase64(byte[] datos) {
        return Base64.getEncoder().encodeToString(datos);
    }

    public static byte[] desdeBase64(String texto) {
        try {
            return Base64.getDecoder().decode(texto);
        } catch (IllegalArgumentException e) {
            throw new CriptoException("Base64 inválido", e);
        }
    }

    public static String aHex(byte[] datos) {
        char[] salida = new char[datos.length * 2];
        for (int i = 0; i < datos.length; i++) {
            int v = datos[i] & 0xFF;
            salida[i * 2] = HEX[v >>> 4];
            salida[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(salida);
    }

    public static byte[] utf8(String texto) {
        return texto.getBytes(StandardCharsets.UTF_8);
    }

    public static String desdeUtf8(byte[] datos) {
        return new String(datos, StandardCharsets.UTF_8);
    }
}
