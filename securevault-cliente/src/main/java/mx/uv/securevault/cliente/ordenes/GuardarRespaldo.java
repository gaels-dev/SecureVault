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
public final class GuardarRespaldo {
    private GuardarRespaldo() {
    }

    public static void guardar(Path destino, DocumentoOrden documento, byte[] contenido) throws IOException {
        Path temporal = null;
        try {
            comprobar(documento, contenido);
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

    private static void comprobar(DocumentoOrden documento, byte[] contenido) throws IOException {
        if (documento == null || contenido == null || contenido.length != documento.getTamanio()
                || contenido.length > DocumentoRespaldo.MAXIMO_BYTES) {
            throw new IOException("El documento recibido está incompleto o excede el tamaño permitido.");
        }
        DocumentoRespaldo.validarFormato(documento.getNombre(), Arrays.copyOf(contenido, 8), contenido.length);
        if (!documento.getHash().equals(HashSHA256.calcularHex(contenido))) {
            throw new IOException("El documento recibido no supera la comprobación de integridad.");
        }
    }
}
