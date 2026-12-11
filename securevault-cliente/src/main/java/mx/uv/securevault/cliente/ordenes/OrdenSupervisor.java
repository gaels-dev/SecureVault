package mx.uv.securevault.cliente.ordenes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mx.uv.securevault.cliente.util.ColumnasVista;
import mx.uv.securevault.common.seguridad.HashSHA256;

/**
 *
 * @author gaels
 */
public final class OrdenSupervisor {
    private final int id;
    private final int solicitanteId;
    private final String solicitante;
    private DatosOrden datos;
    private Instant fecha;
    private String estado;
    private List<DocumentoOrden> documentos = Collections.emptyList();
    private String hashFirma;
    private String estadoFirma = "sin comprobación recibida.";

    public OrdenSupervisor(int id, int solicitanteId, String solicitante) {
        if (id <= 0 || solicitanteId <= 0 || solicitante == null || solicitante.trim().isEmpty()) {
            throw new IllegalArgumentException("La identidad de la orden está incompleta.");
        }
        this.id = id;
        this.solicitanteId = solicitanteId;
        this.solicitante = solicitante;
    }

    public void completar(DatosOrden datos, Instant fecha, String estado) {
        if (datos == null || fecha == null || !("PENDIENTE".equals(estado)
                || "APROBADA".equals(estado) || "RECHAZADA".equals(estado))) {
            throw new IllegalArgumentException("El detalle de la orden está incompleto.");
        }
        this.datos = datos;
        this.fecha = fecha;
        this.estado = estado;
        documentos = Collections.emptyList();
        hashFirma = null;
        estadoFirma = "sin comprobación recibida.";
    }

    public void establecerDocumentos(List<DocumentoOrden> documentos) {
        if (documentos == null || documentos.isEmpty() || documentos.size() > 5
                || documentos.contains(null)) {
            throw new IllegalArgumentException("La lista de documentos de la orden es inválida.");
        }
        this.documentos = Collections.unmodifiableList(new ArrayList<>(documentos));
        hashFirma = null;
        estadoFirma = "sin comprobación recibida.";
    }

    public void establecerFirmaVerificada(byte[] firmaOperador) {
        if (firmaOperador == null || firmaOperador.length == 0 || datos == null) {
            throw new IllegalArgumentException("Falta la firma verificada del Operador.");
        }
        hashFirma = HashSHA256.calcularHex(firmaOperador);
        estadoFirma = "verificada por Core.";
    }

    public void establecerFirmaInvalida(String motivo) {
        if (motivo == null || motivo.trim().isEmpty()) {
            throw new IllegalArgumentException("Falta la causa del rechazo de la firma.");
        }
        hashFirma = null;
        estadoFirma = "no válida. " + motivo;
    }

    public int getId() { return id; }
    public int getSolicitanteId() { return solicitanteId; }
    public String getSolicitante() { return solicitante; }
    public String getEstado() { return estado; }
    public String getHashFirma() { return hashFirma; }
    public String getEstadoFirma() { return estadoFirma; }
    public List<DocumentoOrden> getDocumentos() { return documentos; }

    public String getIdTexto() {
        String texto = Integer.toString(id);
        return texto;
    }

    public String getMonto() {
        String texto = "Detalle pendiente";
        if (datos != null) {
            texto = datos.getMonto() + " MXN";
        }
        return texto;
    }

    public String getBeneficiario() {
        String texto = "Detalle pendiente";
        if (datos != null) {
            texto = datos.getBeneficiario();
        }
        return texto;
    }

    public String getFechaTexto() {
        String texto = "Detalle pendiente";
        if (fecha != null) {
            texto = ColumnasVista.fecha(fecha);
        }
        return texto;
    }

    public String detalle() {
        String texto = "El detalle de la orden todavía no está disponible.";
        if (datos != null) {
            texto = "Orden: " + id + "\nSolicitante: " + solicitante + "\nMonto: " + getMonto()
                    + "\nBeneficiario: " + datos.getBeneficiario() + "\nDescripción: "
                    + datos.getDescripcion() + "\nFecha (UTC): " + getFechaTexto() + "\nEstado: " + estado;
        }
        return texto;
    }
}
