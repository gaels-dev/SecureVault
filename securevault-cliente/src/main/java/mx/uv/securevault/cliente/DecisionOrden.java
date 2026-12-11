package mx.uv.securevault.cliente;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

final class DecisionOrden {
    enum Tipo { APROBADA, RECHAZADA }
    private static final DateTimeFormatter UTC = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
    private final String cadena;
    private final String fechaHora;

    DecisionOrden(OrdenSupervisor orden, Tipo decision, int supervisorId) {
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

    byte[] datosParaFirma() {
        byte[] datos = cadena.getBytes(StandardCharsets.UTF_8);
        return datos;
    }

    String getFechaHora() { return fechaHora; }
}
