package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class DocumentoRespaldo {
    static final int MAXIMO_BYTES = 1_048_576;
    private final String nombre;
    private final long tamanio;
    private final String hash;
    private final Path ruta;

    private DocumentoRespaldo(Path ruta, long tamanio, byte[] huella) {
        this.ruta = ruta;
        this.nombre = ruta.getFileName().toString();
        this.tamanio = tamanio;
        StringBuilder hexadecimal = new StringBuilder();
        for (byte valor : huella) {
            hexadecimal.append(Character.forDigit((valor & 255) >>> 4, 16));
            hexadecimal.append(Character.forDigit(valor & 15, 16));
        }
        this.hash = hexadecimal.toString();
    }

    static DocumentoRespaldo leer(Path ruta) throws IOException {
        if (!Files.isRegularFile(ruta) || !Files.isReadable(ruta)) {
            throw new IOException("No se puede leer el respaldo seleccionado.");
        }
        if (Files.size(ruta) < 1 || Files.size(ruta) > MAXIMO_BYTES) {
            throw new IOException("Cada respaldo debe tener contenido y medir como máximo 1 MiB.");
        }
        byte[] bloque = new byte[8192];
        try (InputStream entrada = Files.newInputStream(ruta)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] cabecera = new byte[8];
            long total = leerContenido(entrada, bloque, cabecera, digest);
            validarFormato(ruta.getFileName().toString(), cabecera, total);
            DocumentoRespaldo documento = new DocumentoRespaldo(ruta, total, digest.digest());
            return documento;
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("No se pudo calcular la huella del documento.", ex);
        } finally {
            Arrays.fill(bloque, (byte) 0);
        }
    }

    private static long leerContenido(InputStream entrada, byte[] bloque,
            byte[] cabecera, MessageDigest digest) throws IOException {
        long total = 0;
        int leidos;
        while ((leidos = entrada.read(bloque)) != -1) {
            if (total + leidos > MAXIMO_BYTES) {
                throw new IOException("Un respaldo supera el máximo de 1 MiB.");
            }
            for (int i = 0; i < leidos && total + i < cabecera.length; i++) {
                cabecera[(int) total + i] = bloque[i];
            }
            digest.update(bloque, 0, leidos);
            total += leidos;
        }
        return total;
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

    byte[] copiarContenido() throws IOException {
        byte[] contenido = new byte[(int) tamanio];
        try (InputStream entrada = Files.newInputStream(ruta)) {
            int posicion = 0;
            while (posicion < contenido.length) {
                int leidos = entrada.read(contenido, posicion, contenido.length - posicion);
                if (leidos < 0) {
                    throw new IOException("Un respaldo cambió desde la revisión. Revisa nuevamente la orden.");
                }
                posicion += leidos;
            }
            if (entrada.read() != -1 || !hash.equals(HashSHA256.calcularHex(contenido))) {
                throw new IOException("Un respaldo cambió desde la revisión. Revisa nuevamente la orden.");
            }
            return contenido;
        } catch (IOException | RuntimeException ex) {
            Memoria.limpiar(contenido);
            throw ex;
        }
    }

    @Override
    public String toString() {
        String detalle = nombre + " (" + tamanio + " bytes)";
        return detalle;
    }
}
