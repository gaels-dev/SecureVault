package mx.uv.securevault.cliente.auditoria;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import mx.uv.securevault.cliente.util.ColumnasVista;

/**
 *
 * @author gaels
 */
public final class InformeIntegridad {
    private final List<ResultadoRegistro> resultados;
    private final Instant fecha;
    private final int fallos;

    public InformeIntegridad(List<ResultadoRegistro> resultados, Instant fecha) {
        if (resultados == null || fecha == null) {
            throw new IllegalArgumentException("El informe de integridad está incompleto.");
        }
        long anterior = 0;
        int alterados = 0;
        for (ResultadoRegistro resultado : resultados) {
            if (resultado == null || resultado.getId() <= anterior) {
                throw new IllegalArgumentException("Los resultados deben estar ordenados y sin registros repetidos.");
            }
            anterior = resultado.getId();
            if (!resultado.isCorrecto()) {
                alterados++;
            }
        }
        this.resultados = Collections.unmodifiableList(new ArrayList<>(resultados));
        this.fecha = fecha;
        this.fallos = alterados;
    }

    public List<ResultadoRegistro> getResultados() { return resultados; }
    public boolean tieneFallos() { return fallos > 0; }

    public String resumen() {
        String texto = "No había registros para verificar.";
        if (!resultados.isEmpty()) {
            String estado = "Sin inconsistencias detectadas";
            if (fallos > 0) {
                estado = "Integridad comprometida";
            }
            texto = estado + ". Examinados: " + resultados.size() + ". Correctos: "
                    + (resultados.size() - fallos) + ". Con fallos: " + fallos + "."
                    + " IDs incluidos: " + resultados.get(0).getId() + " a "
                    + resultados.get(resultados.size() - 1).getId() + ".";
        }
        texto += " Verificación (UTC): " + ColumnasVista.fecha(fecha) + ".";
        return texto;
    }
}
