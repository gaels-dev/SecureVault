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
    private final EventoAuditoria evento;

    public RegistroAuditoria(long id, Instant fecha, EventoAuditoria evento) {
        if (id <= 0 || fecha == null || evento == null) {
            throw new IllegalArgumentException("El registro de bitácora está incompleto.");
        }
        this.id = id;
        this.fecha = fecha;
        this.evento = evento;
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

    public String getEvento() { return evento.getEvento(); }
    public String getUsuario() { return evento.getUsuario(); }
    public String getDetalle() { return evento.getDetalle(); }
}
