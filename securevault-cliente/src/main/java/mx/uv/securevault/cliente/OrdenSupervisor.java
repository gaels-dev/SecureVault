package mx.uv.securevault.cliente;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mx.uv.securevault.common.seguridad.HashSHA256;

final class OrdenSupervisor {
    private final int id;
    private final int solicitanteId;
    private final String solicitante;
    private DatosOrden datos;
    private Instant fecha;
    private String estado;
    private List<DocumentoOrden> documentos = Collections.emptyList();
    private String hashFirma;
    private String estadoFirma = "sin comprobación recibida.";

    OrdenSupervisor(int id, int solicitanteId, String solicitante) {
        if (id <= 0 || solicitanteId <= 0 || solicitante == null || solicitante.trim().isEmpty()) {
            throw new IllegalArgumentException("La identidad de la orden está incompleta.");
        }
        this.id = id;
        this.solicitanteId = solicitanteId;
        this.solicitante = solicitante;
    }

    void completar(DatosOrden datos, Instant fecha, String estado) {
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

    void establecerDocumentos(List<DocumentoOrden> documentos) {
        if (documentos == null || documentos.isEmpty() || documentos.size() > 5
                || documentos.contains(null)) {
            throw new IllegalArgumentException("La lista de documentos de la orden es inválida.");
        }
        this.documentos = Collections.unmodifiableList(new ArrayList<>(documentos));
        hashFirma = null;
        estadoFirma = "sin comprobación recibida.";
    }

    void establecerFirmaVerificada(byte[] firmaOperador) {
        if (firmaOperador == null || firmaOperador.length == 0 || datos == null) {
            throw new IllegalArgumentException("Falta la firma verificada del Operador.");
        }
        hashFirma = HashSHA256.calcularHex(firmaOperador);
        estadoFirma = "verificada por Core.";
    }

    void establecerFirmaInvalida(String motivo) {
        if (motivo == null || motivo.trim().isEmpty()) {
            throw new IllegalArgumentException("Falta la causa del rechazo de la firma.");
        }
        hashFirma = null;
        estadoFirma = "no válida. " + motivo;
    }

    int getId() { return id; }
    int getSolicitanteId() { return solicitanteId; }
    String getSolicitante() { return solicitante; }
    String getEstado() { return estado; }
    String getHashFirma() { return hashFirma; }
    String getEstadoFirma() { return estadoFirma; }
    List<DocumentoOrden> getDocumentos() { return documentos; }

    String getIdTexto() {
        String texto = Integer.toString(id);
        return texto;
    }

    String getMonto() {
        String texto = "Detalle pendiente";
        if (datos != null) {
            texto = datos.getMonto() + " MXN";
        }
        return texto;
    }

    String getBeneficiario() {
        String texto = "Detalle pendiente";
        if (datos != null) {
            texto = datos.getBeneficiario();
        }
        return texto;
    }

    String getFechaTexto() {
        String texto = "Detalle pendiente";
        if (fecha != null) {
            texto = ColumnasVista.fecha(fecha);
        }
        return texto;
    }

    String detalle() {
        String texto = "El detalle de la orden todavía no está disponible.";
        if (datos != null) {
            texto = "Orden: " + id + "\nSolicitante: " + solicitante + "\nMonto: " + getMonto()
                    + "\nBeneficiario: " + datos.getBeneficiario() + "\nDescripción: "
                    + datos.getDescripcion() + "\nFecha (UTC): " + getFechaTexto() + "\nEstado: " + estado;
        }
        return texto;
    }
}
