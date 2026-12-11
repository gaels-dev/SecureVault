package mx.uv.securevault.cliente.ordenes;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Base64;
import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.ColumnasVista;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class OrdenSupervisor {
    public enum TipoDecision { APROBADA, RECHAZADA }
    private String fechaDecision;
    private TipoDecision decision;
    private int supervisorDecision;
    private byte[] firmaDecision;
    private final int id;
    private final int solicitanteId;
    private final String solicitante;
    private String descripcion;
    private Instant fecha;
    private String estado;
    private String monto;
    private String beneficiario;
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

    public OrdenSupervisor(int id, String solicitante) {
        if (id <= 0 || solicitante == null || solicitante.trim().isEmpty()) {
            throw new IllegalArgumentException("La identidad de la orden está incompleta.");
        }
        this.id = id;
        this.solicitanteId = 0;
        this.solicitante = solicitante;
    }

    public void completarResumen(String monto, String beneficiario, Instant fecha) {
        this.monto = monto;
        this.beneficiario = beneficiario;
        this.fecha = fecha;
    }

    public void establecerEstado(String estado) {
        if (!("PENDIENTE".equals(estado) || "APROBADA".equals(estado) || "RECHAZADA".equals(estado))) {
            throw new IllegalArgumentException("Estado de orden inválido.");
        }
        this.estado = estado;
    }

    public void completar(DatosOrden datos, Instant fecha, String estado) {
        if (datos == null || fecha == null || !("PENDIENTE".equals(estado)
                || "APROBADA".equals(estado) || "RECHAZADA".equals(estado))) {
            throw new IllegalArgumentException("El detalle de la orden está incompleto.");
        }
        monto = datos.getMonto();
        beneficiario = datos.getBeneficiario();
        descripcion = datos.getDescripcion();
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
        if (firmaOperador == null || firmaOperador.length == 0 || descripcion == null) {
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
        if (monto != null) {
            texto = monto;
        }
        return texto;
    }

    public String getBeneficiario() {
        String texto = "Detalle pendiente";
        if (beneficiario != null) {
            texto = beneficiario;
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
        if (descripcion != null) {
            texto = "Orden: " + id + "\nSolicitante: " + solicitante + "\nMonto: " + getMonto() + " MXN"
                    + "\nBeneficiario: " + beneficiario + "\nDescripción: "
                    + descripcion + "\nFecha (UTC): " + getFechaTexto() + "\nEstado: " + estado;
        }
        return texto;
    }

    public byte[] prepararDecision(TipoDecision decision, int supervisorId) {
        if (decision == null || supervisorId <= 0 || solicitanteId <= 0 || supervisorId == solicitanteId) {
            throw new IllegalArgumentException("No puedes resolver una orden propia.");
        }
        if (!"PENDIENTE".equals(estado) || hashFirma == null) {
            throw new IllegalArgumentException("La orden debe estar pendiente y su firma verificada por Core.");
        }
        limpiarDecision();
        this.decision = decision;
        supervisorDecision = supervisorId;
        fechaDecision = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        String cadena = id + "|" + decision.name() + "|" + hashFirma + "|" + supervisorId + "|" + fechaDecision;
        byte[] datos = cadena.getBytes(StandardCharsets.UTF_8);
        return datos;
    }

    public String getFechaDecision() {
        return fechaDecision;
    }

    public TipoDecision getDecision() {
        return decision;
    }

    public boolean tieneFirmaDecision() {
        boolean firmada = firmaDecision != null;
        return firmada;
    }

    public void establecerFirmaDecision(byte[] firma) {
        if (decision == null || fechaDecision == null || firma == null || firma.length == 0) {
            throw new IllegalStateException("Prepara la decisión antes de firmarla.");
        }
        Memoria.limpiar(firmaDecision);
        firmaDecision = firma.clone();
    }

    JsonObject datosDecision(int supervisorId) {
        if (firmaDecision == null || supervisorId != supervisorDecision || decision == null) {
            throw new IllegalStateException("La decisión debe estar firmada por el Supervisor conectado.");
        }
        JsonObject datos = new JsonObject();
        datos.addProperty("idOrden", id);
        datos.addProperty("fechaHora", fechaDecision);
        datos.addProperty("firma", Base64.getEncoder().encodeToString(firmaDecision));
        return datos;
    }

    public void limpiarDecision() {
        Memoria.limpiar(firmaDecision);
        firmaDecision = null;
        fechaDecision = null;
        decision = null;
        supervisorDecision = 0;
    }
}
