package mx.uv.securevault.cliente;

final class ResultadoRegistro {
    private final RegistroAuditoria registro;
    private final boolean correcto;
    private final String motivo;

    ResultadoRegistro(RegistroAuditoria registro, boolean correcto, String motivo) {
        if (registro == null || motivo == null || (!correcto && motivo.trim().isEmpty())
                || (correcto && !motivo.isEmpty())) {
            throw new IllegalArgumentException("El resultado de integridad está incompleto o es contradictorio.");
        }
        this.registro = registro;
        this.correcto = correcto;
        this.motivo = motivo;
    }

    long getId() { return registro.getId(); }
    String getIdTexto() { return registro.getIdTexto(); }
    String getFecha() { return registro.getFecha(); }
    String getEvento() { return registro.getEvento(); }
    boolean isCorrecto() { return correcto; }
    String getMotivo() { return motivo; }

    String getResultado() {
        String texto = "Alterado";
        if (correcto) {
            texto = "Correcto";
        }
        return texto;
    }
}
