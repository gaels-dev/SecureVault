package mx.uv.securevault.cliente.auditoria;

/**
 *
 * @author gaels
 */
public final class EventoAuditoria {
    private final String evento;
    private final String usuario;
    private final String detalle;

    public EventoAuditoria(String evento, String usuario, String detalle) {
        if (evento == null || evento.trim().isEmpty() || detalle == null) {
            throw new IllegalArgumentException("El evento de bitácora está incompleto.");
        }
        this.evento = evento;
        String identidad = "Sistema";
        if (usuario != null && !usuario.trim().isEmpty()) {
            identidad = usuario;
        }
        this.usuario = identidad;
        this.detalle = detalle;
    }

    public String getEvento() { return evento; }
    public String getUsuario() { return usuario; }
    public String getDetalle() { return detalle; }
}
