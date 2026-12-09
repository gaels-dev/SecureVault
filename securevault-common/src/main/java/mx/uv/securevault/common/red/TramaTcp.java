package mx.uv.securevault.common.red;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Delimita cada trama con su longitud en 4 bytes (big-endian). */
public final class TramaTcp {
    private final int maxBytes;

    public TramaTcp(int maxBytes) {
        if (maxBytes < 1) {
            throw new IllegalArgumentException("El máximo de bytes debe ser positivo");
        }
        this.maxBytes = maxBytes;
    }

    public byte[] leer(InputStream entrada) throws IOException {
        DataInputStream datos = new DataInputStream(entrada);
        int longitud = datos.readInt();
        validarLongitud(longitud);

        byte[] contenido = new byte[longitud];
        datos.readFully(contenido);
        return contenido;
    }

    public void escribir(OutputStream salida, byte[] contenido) throws IOException {
        validarLongitud(contenido.length);

        DataOutputStream datos = new DataOutputStream(salida);
        datos.writeInt(contenido.length);
        datos.write(contenido);
        datos.flush();
    }

    private void validarLongitud(int longitud) throws IOException {
        if (longitud < 1 || longitud > maxBytes) {
            throw new IOException("Longitud de trama fuera del límite permitido");
        }
    }
}
