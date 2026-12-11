package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;


/**
 *
 * @author gaels
 */
public final class DocumentoOrden {
    private final int id;
    private final String nombre;
    private final long tamanio;
    private final String hash;

    public DocumentoOrden(int id, String nombre, long tamanio, String hash) {
        if (id <= 0 || nombre == null || nombre.trim().isEmpty() || nombre.contains("/")
                || nombre.contains("\\") || nombre.contains("\0") || nombre.equals(".") || nombre.equals("..")) {
            throw new IllegalArgumentException("El documento no tiene un identificador o nombre válido.");
        }
        if (tamanio < 1 || tamanio > DocumentoRespaldo.MAXIMO_BYTES
                || hash == null || !hash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("El documento no tiene un tamaño o huella válidos.");
        }
        this.id = id;
        this.nombre = nombre;
        this.tamanio = tamanio;
        this.hash = hash;
    }

    public int getId() {
        return id;
    }

    public String getNombre() {
        return nombre;
    }

    public long getTamanio() {
        return tamanio;
    }

    public String getTamanioTexto() {
        String texto = tamanio + " bytes";
        return texto;
    }

    public String getHash() {
        return hash;
    }

    public void guardar(Path destino, byte[] contenido) throws IOException {
        Path temporal = null;
        try {
            comprobar(contenido);
            Path absoluta = destino.toAbsolutePath();
            temporal = Files.createTempFile(absoluta.getParent(), ".securevault-", ".tmp");
            Files.write(temporal, contenido);
            try {
                Files.move(temporal, absoluta, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporal, absoluta, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Memoria.limpiar(contenido);
            if (temporal != null) {
                Files.deleteIfExists(temporal);
            }
        }
    }

    public void comprobar(byte[] contenido) throws IOException {
        if (contenido == null || contenido.length != tamanio
                || contenido.length > DocumentoRespaldo.MAXIMO_BYTES) {
            throw new IOException("El documento recibido está incompleto o excede el tamaño permitido.");
        }
        DocumentoRespaldo.validarFormato(nombre, Arrays.copyOf(contenido, 8), contenido.length);
        if (!hash.equals(HashSHA256.calcularHex(contenido))) {
            throw new IOException("El documento recibido no supera la comprobación de integridad.");
        }
    }
}
