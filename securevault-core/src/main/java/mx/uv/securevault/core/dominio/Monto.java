package mx.uv.securevault.core.dominio;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 *
 * @author leslie
 */
public final class Monto {

    private static final BigDecimal MINIMO = new BigDecimal("0.01");
    private static final BigDecimal MAXIMO = new BigDecimal("1000000.00");
    private final BigDecimal valor;

    public Monto(String texto) throws DatoInvalidoException {
        if (texto == null || !texto.matches("\\d{1,7}(\\.\\d{1,2})?")) {
            throw new DatoInvalidoException("Monto con formato inválido");
        }
        BigDecimal v = new BigDecimal(texto).setScale(2, RoundingMode.UNNECESSARY);
        if (v.compareTo(MINIMO) < 0 || v.compareTo(MAXIMO) > 0) {
            throw new DatoInvalidoException("Monto fuera de rango (0.01 a 1,000,000.00)");
        }
        this.valor = v;
    }

    public BigDecimal getValor() {
        return valor;
    }

    /**
     * Formato fijo para la cadena firmada: siempre 2 decimales.
     */
    public String paraFirma() {
        return valor.toPlainString();
    }
}
