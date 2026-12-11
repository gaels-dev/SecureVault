package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class DocumentoRespaldo implements AutoCloseable {
    static final int MAXIMO_BYTES = 1_048_576;
    private final String nombre;
    private final long tamanio;
    private final String hash;
    private byte[] contenido;

    private DocumentoRespaldo(Path ruta, byte[] contenido) {
        nombre = ruta.getFileName().toString();
        tamanio = contenido.length;
        hash = HashSHA256.calcularHex(contenido);
        this.contenido = contenido;
    }

    static DocumentoRespaldo leer(Path ruta) throws IOException {
        if (!Files.isRegularFile(ruta) || !Files.isReadable(ruta)) {
            throw new IOException("No se puede leer el respaldo seleccionado.");
        }
        long tamanio = Files.size(ruta);
        if (tamanio < 1 || tamanio > MAXIMO_BYTES) {
            throw new IOException("Cada respaldo debe tener contenido y medir como máximo 1 MiB.");
        }
        byte[] contenido = new byte[(int) tamanio];
        try (InputStream entrada = Files.newInputStream(ruta)) {
            int posicion = 0;
            while (posicion < contenido.length) {
                int leidos = entrada.read(contenido, posicion, contenido.length - posicion);
                if (leidos < 0) {
                    throw new IOException("El respaldo cambió mientras se leía. Selecciónalo nuevamente.");
                }
                posicion += leidos;
            }
            if (entrada.read() != -1) {
                throw new IOException("El respaldo cambió de tamaño mientras se leía.");
            }
            validarFormato(ruta.getFileName().toString(), Arrays.copyOf(contenido, 8), contenido.length);
            DocumentoRespaldo documento = new DocumentoRespaldo(ruta, contenido);
            return documento;
        } catch (IOException | RuntimeException ex) {
            Memoria.limpiar(contenido);
            throw ex;
        }
    }

    static void validarFormato(String nombre, byte[] cabecera, long total) throws IOException {
        String minusculas = nombre.toLowerCase(Locale.ROOT);
        boolean valido = false;
        if (minusculas.endsWith(".pdf")) {
            valido = total >= 5 && coincide(cabecera, new int[]{37, 80, 68, 70, 45});
        } else if (minusculas.endsWith(".jpg") || minusculas.endsWith(".jpeg")) {
            valido = total >= 3 && coincide(cabecera, new int[]{255, 216, 255});
        } else if (minusculas.endsWith(".png")) {
            valido = total >= 8 && coincide(cabecera, new int[]{137, 80, 78, 71, 13, 10, 26, 10});
        }
        if (!valido) {
            throw new IOException("El respaldo debe ser PDF, JPG, JPEG o PNG y coincidir con su extensión.");
        }
    }

    private static boolean coincide(byte[] cabecera, int[] firma) {
        for (int i = 0; i < firma.length; i++) {
            if ((cabecera[i] & 255) != firma[i]) {
                return false;
            }
        }
        return true;
    }

    String getHash() {
        return hash;
    }

    byte[] consumirContenido() {
        if (contenido == null) {
            throw new IllegalStateException("El contenido del respaldo ya fue transferido o limpiado.");
        }
        byte[] bytes = contenido;
        contenido = null;
        return bytes;
    }

    @Override
    public void close() {
        Memoria.limpiar(contenido);
        contenido = null;
    }

    @Override
    public String toString() {
        String detalle = nombre + " (" + tamanio + " bytes)";
        return detalle;
    }
}
