package mx.uv.securevault.common.seguridad;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class Memoria {

    private Memoria() {
    }

    public static void limpiar(char[] secreto) {
        if (secreto != null) {
            Arrays.fill(secreto, '\0');
        }
    }

    public static void limpiar(byte[] secreto) {
        if (secreto != null) {
            Arrays.fill(secreto, (byte) 0);
        }
    }

    public static byte[] aBytesUtf8(char[] secreto) {
        ByteBuffer bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(secreto));
        byte[] salida = Arrays.copyOfRange(bb.array(), bb.position(), bb.limit());
        Arrays.fill(bb.array(), (byte) 0);
        return salida;
    }
}
