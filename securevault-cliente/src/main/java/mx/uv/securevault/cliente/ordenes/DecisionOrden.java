package mx.uv.securevault.cliente.ordenes;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 *
 * @author gaels
 */
public final class DecisionOrden {
    public enum Tipo { APROBADA, RECHAZADA }
    private static final DateTimeFormatter UTC = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
    private final String cadena;
    private final String fechaHora;

    public DecisionOrden(OrdenSupervisor orden, Tipo decision, int supervisorId) {
        if (orden == null || decision == null || supervisorId <= 0
                || supervisorId == orden.getSolicitanteId()) {
            throw new IllegalArgumentException("No puedes resolver una orden propia.");
        }
        if (!"PENDIENTE".equals(orden.getEstado()) || orden.getHashFirma() == null) {
            throw new IllegalArgumentException("La orden debe estar pendiente y su firma verificada por Core.");
        }
        fechaHora = UTC.format(Instant.now());
        cadena = orden.getId() + "|" + decision.name() + "|" + orden.getHashFirma()
                + "|" + supervisorId + "|" + fechaHora;
    }

    public byte[] datosParaFirma() {
        byte[] datos = cadena.getBytes(StandardCharsets.UTF_8);
        return datos;
    }

    public String getFechaHora() { return fechaHora; }
}
