package mx.uv.securevault.core.dominio;

import java.util.Arrays;

/**
 *
 * @author leslie
 */
public class Documento {

    public static final int TAMANO_MAXIMO = 1024 * 1024;
    private final String tipo;
    private final byte[] contenido;

    public Documento(byte[] bytes) throws DatoInvalidoException {
        if (bytes == null || bytes.length == 0) {
            throw new DatoInvalidoException("Documento vacío");
        }
        if (bytes.length > TAMANO_MAXIMO) {
            throw new DatoInvalidoException("Documento mayor a 1 MiB");
        }
        this.tipo = detectarTipo(bytes);
        this.contenido = Arrays.copyOf(bytes, bytes.length);
    }

    private static String detectarTipo(byte[] b) throws DatoInvalidoException {
        if (empiezaCon(b, 0x25, 0x50, 0x44, 0x46)) {
            return "PDF";
        }
        if (empiezaCon(b, 0xFF, 0xD8, 0xFF)) {
            return "JPG";
        }
        if (empiezaCon(b, 0x89, 0x50, 0x4E, 0x47)) {
            return "PNG";
        }
        throw new DatoInvalidoException("Tipo de documento no permitido");
    }

    private static boolean empiezaCon(byte[] b, int... firma) {
        if (b.length < firma.length) {
            return false;
        }
        for (int i = 0; i < firma.length; i++) {
            if ((b[i] & 0xFF) != firma[i]) {
                return false;
            }
        }
        return true;
    }

    public String getTipo() {
        return tipo;
    }

    public int getTamano() {
        return contenido.length;
    }

    public byte[] getContenido() {
        return Arrays.copyOf(contenido, contenido.length);
    }
}
