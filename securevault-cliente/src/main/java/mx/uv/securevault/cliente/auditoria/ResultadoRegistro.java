package mx.uv.securevault.cliente.auditoria;

/**
 *
 * @author gaels
 */
public final class ResultadoRegistro {
    private final RegistroAuditoria registro;
    private final long idOrden;
    private final String estadoOrden;
    private final boolean correcto;
    private final String motivo;

    public ResultadoRegistro(RegistroAuditoria registro, boolean correcto, String motivo) {
        validar(correcto, motivo);
        if (registro == null) {
            throw new IllegalArgumentException("Falta el registro verificado.");
        }
        this.registro = registro;
        idOrden = 0;
        estadoOrden = null;
        this.correcto = correcto;
        this.motivo = motivo;
    }

    public ResultadoRegistro(long idOrden, String estadoOrden, boolean correcto, String motivo) {
        validar(correcto, motivo);
        if (idOrden < 1 || !("PENDIENTE".equals(estadoOrden)
                || "APROBADA".equals(estadoOrden) || "RECHAZADA".equals(estadoOrden))) {
            throw new IllegalArgumentException("La orden verificada está incompleta.");
        }
        registro = null;
        this.idOrden = idOrden;
        this.estadoOrden = estadoOrden;
        this.correcto = correcto;
        this.motivo = motivo;
    }

    private static void validar(boolean correcto, String motivo) {
        if (motivo == null || (!correcto && motivo.trim().isEmpty()) || (correcto && !motivo.isEmpty())) {
            throw new IllegalArgumentException("El resultado de integridad está incompleto o es contradictorio.");
        }
    }

    public long getId() {
        long id = idOrden;
        if (registro != null) {
            id = registro.getId();
        }
        return id;
    }

    public String getIdTexto() {
        String texto = Long.toString(getId());
        return texto;
    }

    public String getOrigen() {
        String texto = "Orden";
        if (registro != null) {
            texto = "Bitácora";
        }
        return texto;
    }

    public String getFecha() {
        String texto = "No aplica";
        if (registro != null) {
            texto = registro.getFecha();
        }
        return texto;
    }

    public String getEvento() {
        String texto = "Estado: " + estadoOrden;
        if (registro != null) {
            texto = registro.getEvento();
        }
        return texto;
    }
    public boolean isCorrecto() { return correcto; }
    public String getMotivo() { return motivo; }

    public String detalleCompleto() {
        String texto = "Orden: " + idOrden + "\nEstado: " + estadoOrden;
        if (registro != null) {
            texto = registro.detalleCompleto();
        }
        texto += "\nResultado: " + getResultado();
        if (!motivo.isEmpty()) {
            texto += "\nCausa: " + motivo;
        }
        return texto;
    }

    public String getResultado() {
        String texto = "Alterado";
        if (correcto) {
            texto = "Correcto";
        }
        return texto;
    }
}
