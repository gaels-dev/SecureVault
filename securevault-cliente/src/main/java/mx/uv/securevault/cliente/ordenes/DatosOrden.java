package mx.uv.securevault.cliente.ordenes;

import java.math.BigDecimal;
import javafx.scene.control.TextFormatter;

/**
 *
 * @author gaels
 */
public final class DatosOrden {
    static final BigDecimal MINIMO = new BigDecimal("0.01");
    static final BigDecimal MAXIMO = new BigDecimal("1000000.00");
    private final BigDecimal monto;
    private final String beneficiario;
    private final String descripcion;

    public DatosOrden(String importe, String beneficiario, String descripcion) {
        this.monto = validarMonto(importe);
        this.beneficiario = validarTexto(beneficiario, 3, 100);
        this.descripcion = validarTexto(descripcion, 1, 500);
    }

    public static TextFormatter.Change filtrarMonto(TextFormatter.Change cambio) {
        String texto = cambio.getControlNewText();
        if (!texto.matches("([0-9]{1,7}([.,][0-9]{0,2})?)?")) {
            return null;
        }
        if (!texto.isEmpty()) {
            BigDecimal valor = new BigDecimal(texto.replace(',', '.'));
            if (valor.compareTo(MAXIMO) > 0) {
                return null;
            }
            if (texto.matches("[0-9]+[.,][0-9]{2}") && valor.compareTo(MINIMO) < 0) {
                return null;
            }
        }
        return cambio;
    }

    public static BigDecimal validarMonto(String texto) {
        if (texto == null || !texto.matches("[0-9]{1,7}([.,][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Escribe un monto válido con hasta dos decimales.");
        }
        BigDecimal valor = new BigDecimal(texto.replace(',', '.'));
        if (valor.compareTo(MINIMO) < 0 || valor.compareTo(MAXIMO) > 0) {
            throw new IllegalArgumentException("El monto debe estar entre 0.01 y 1,000,000.00 MXN.");
        }
        BigDecimal normalizado = valor.setScale(2);
        return normalizado;
    }

    private static String validarTexto(String texto, int minimo, int maximo) {
        if (texto == null) {
            throw new IllegalArgumentException("Completa el beneficiario y la descripción.");
        }
        if (texto.contains("|") || texto.contains("\n") || texto.contains("\r") || texto.contains("\t")) {
            throw new IllegalArgumentException("Los textos no admiten |, saltos de línea ni tabuladores.");
        }
        String limpio = texto.trim();
        if (limpio.length() < minimo || limpio.length() > maximo) {
            throw new IllegalArgumentException("Beneficiario: 3 a 100 caracteres. Descripción: 1 a 500.");
        }
        return limpio;
    }

    String getMonto() {
        String importe = monto.toPlainString();
        return importe;
    }

    String getBeneficiario() {
        return beneficiario;
    }

    String getDescripcion() {
        return descripcion;
    }
}
