package mx.uv.securevault.common.seguridad;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class HashSHA256 {

    public static final String ALGORITMO = "SHA-256";
    public static final String GENESIS = "0000000000000000000000000000000000000000000000000000000000000000";

    private HashSHA256() {
    }

    public static byte[] calcular(byte[] datos) {
        try {
            return MessageDigest.getInstance(ALGORITMO).digest(datos);
        } catch (NoSuchAlgorithmException e) {
            throw new CriptoException("SHA-256 no disponible", e);
        }
    }

    public static String calcularHex(byte[] datos) {
        return Codificacion.aHex(calcular(datos));
    }

    public static String calcularHex(String texto) {
        return calcularHex(Codificacion.utf8(texto));
    }

    public static String encadenar(String hashAnterior, String contenidoRegistro) {
        return calcularHex(hashAnterior + "|" + contenidoRegistro);
    }

    public static boolean iguales(String hexA, String hexB) {
        if (hexA == null || hexB == null) {
            return false;
        }
        return MessageDigest.isEqual(Codificacion.utf8(hexA), Codificacion.utf8(hexB));
    }
}
