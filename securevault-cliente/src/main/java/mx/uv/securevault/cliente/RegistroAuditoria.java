package mx.uv.securevault.cliente;

import java.time.Instant;

final class RegistroAuditoria {
    private final long id;
    private final Instant fecha;
    private final EventoAuditoria evento;

    RegistroAuditoria(long id, Instant fecha, EventoAuditoria evento) {
        if (id <= 0 || fecha == null || evento == null) {
            throw new IllegalArgumentException("El registro de bitácora está incompleto.");
        }
        this.id = id;
        this.fecha = fecha;
        this.evento = evento;
    }

    long getId() { return id; }

    String getIdTexto() {
        String texto = Long.toString(id);
        return texto;
    }

    String getFecha() {
        String texto = ColumnasVista.fecha(fecha);
        return texto;
    }

    String getEvento() { return evento.getEvento(); }
    String getUsuario() { return evento.getUsuario(); }
    String getDetalle() { return evento.getDetalle(); }
}
