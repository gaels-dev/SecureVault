package mx.uv.securevault.cliente.auditoria;

/**
 *
 * @author gaels
 */
public final class ResultadoRegistro {
    private final RegistroAuditoria registro;
    private final boolean correcto;
    private final String motivo;

    public ResultadoRegistro(RegistroAuditoria registro, boolean correcto, String motivo) {
        if (registro == null || motivo == null || (!correcto && motivo.trim().isEmpty())
                || (correcto && !motivo.isEmpty())) {
            throw new IllegalArgumentException("El resultado de integridad está incompleto o es contradictorio.");
        }
        this.registro = registro;
        this.correcto = correcto;
        this.motivo = motivo;
    }

    public long getId() { return registro.getId(); }
    public String getIdTexto() { return registro.getIdTexto(); }
    public String getFecha() { return registro.getFecha(); }
    public String getEvento() { return registro.getEvento(); }
    public boolean isCorrecto() { return correcto; }
    public String getMotivo() { return motivo; }

    public String getResultado() {
        String texto = "Alterado";
        if (correcto) {
            texto = "Correcto";
        }
        return texto;
    }
}
