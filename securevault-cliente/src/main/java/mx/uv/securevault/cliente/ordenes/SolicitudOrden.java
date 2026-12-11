package mx.uv.securevault.cliente.ordenes;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 *
 * @author gaels
 */
public final class SolicitudOrden {
    private static final DateTimeFormatter FORMATO = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
    private final String idSolicitud = UUID.randomUUID().toString();
    private final String fechaHora = FORMATO.format(Instant.now());
    private final int operadorId;
    private final DatosOrden datos;
    private final List<DocumentoRespaldo> documentos;

    public SolicitudOrden(int operadorId, DatosOrden datos, List<DocumentoRespaldo> documentos) {
        if (operadorId <= 0 || datos == null) {
            throw new IllegalArgumentException("Se necesita una sesión de Operador válida.");
        }
        if (documentos == null || documentos.isEmpty() || documentos.size() > 5) {
            throw new IllegalArgumentException("Selecciona entre uno y cinco documentos.");
        }
        this.operadorId = operadorId;
        this.datos = datos;
        this.documentos = new ArrayList<>(documentos);
    }

    public static List<DocumentoRespaldo> leerDocumentos(List<File> archivos) throws IOException {
        if (archivos == null || archivos.isEmpty() || archivos.size() > 5) {
            throw new IllegalArgumentException("Selecciona entre uno y cinco documentos.");
        }
        List<DocumentoRespaldo> documentos = new ArrayList<>();
        List<java.nio.file.Path> rutas = new ArrayList<>();
        for (File archivo : archivos) {
            java.nio.file.Path ruta = archivo.toPath().toRealPath();
            for (java.nio.file.Path anterior : rutas) {
                if (java.nio.file.Files.isSameFile(anterior, ruta)) {
                    throw new IllegalArgumentException("No agregues el mismo respaldo más de una vez.");
                }
            }
            rutas.add(ruta);
            documentos.add(DocumentoRespaldo.leer(ruta));
        }
        return documentos;
    }

    public byte[] datosParaFirma() {
        StringBuilder hashes = new StringBuilder();
        for (DocumentoRespaldo documento : documentos) {
            if (hashes.length() > 0) {
                hashes.append(',');
            }
            hashes.append(documento.getHash());
        }
        String cadena = operadorId + "|" + datos.getMonto() + "|" + datos.getBeneficiario()
                + "|" + datos.getDescripcion() + "|" + fechaHora + "|" + hashes;
        byte[] contenido = cadena.getBytes(StandardCharsets.UTF_8);
        return contenido;
    }

    public String resumen() {
        StringBuilder texto = new StringBuilder("Monto: " + datos.getMonto() + " MXN\nBeneficiario: "
                + datos.getBeneficiario() + "\nDescripción: " + datos.getDescripcion()
                + "\nFecha de revisión (UTC): " + fechaHora + "\nRespaldos:");
        for (DocumentoRespaldo documento : documentos) {
            texto.append("\n- ").append(documento);
        }
        texto.append("\n\nRevisión local; la orden todavía no se ha enviado ni registrado.");
        String resumen = texto.toString();
        return resumen;
    }

    public String getFechaHora() {
        return fechaHora;
    }

    public String getIdSolicitud() {
        return idSolicitud;
    }
}
