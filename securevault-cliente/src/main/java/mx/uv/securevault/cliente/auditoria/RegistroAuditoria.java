package mx.uv.securevault.cliente.auditoria;

import java.time.Instant;
import mx.uv.securevault.cliente.util.ColumnasVista;

/**
 *
 * @author gaels
 */
public final class RegistroAuditoria {
    private final long id;
    private final Instant fecha;
    private final String evento;
    private final String usuario;
    private final String detalle;

    public RegistroAuditoria(long id, Instant fecha, String evento, String usuario, String detalle) {
        if (id <= 0 || fecha == null || evento == null || evento.trim().isEmpty() || detalle == null) {
            throw new IllegalArgumentException("El registro de bitácora está incompleto.");
        }
        this.id = id;
        this.fecha = fecha;
        this.evento = evento;
        String identidad = "Sistema";
        if (usuario != null && !usuario.trim().isEmpty()) {
            identidad = usuario;
        }
        this.usuario = identidad;
        this.detalle = detalle;
    }

    public long getId() { return id; }

    public String getIdTexto() {
        String texto = Long.toString(id);
        return texto;
    }

    public String getFecha() {
        String texto = ColumnasVista.fecha(fecha);
        return texto;
    }

    public String getEvento() { return evento; }
    public String getUsuario() { return usuario; }
    public String getDetalle() { return detalle; }

    public String detalleCompleto() {
        String texto = "Registro: " + id + "\nFecha (UTC): " + getFecha() + "\nUsuario: "
                + usuario + "\nEvento: " + evento + "\nDetalle: " + detalle;
        return texto;
    }
}
