package mx.uv.securevault.core.dominio;

/**
 *
 * @author leslie
 */
public final class TextoSeguro {

    private final String valor;

    private TextoSeguro(String valor) {
        this.valor = valor;
    }
    
    public static TextoSeguro beneficiario(String texto) throws DatoInvalidoException {
        return new TextoSeguro(validar(texto, "Beneficiario", 3, 100));
    }
    
    public static TextoSeguro descripcion(String texto) throws DatoInvalidoException {
        return new TextoSeguro(validar(texto, "Descripción", 1, 500));
    }
    
    private static String validar(String texto, String campo, int min, int max)
            throws DatoInvalidoException {
        if (texto == null) {
            throw new DatoInvalidoException(campo + " obligatorio");
        }
        String t = texto.trim();
        if (t.length() < min || t.length() > max) {
            throw new DatoInvalidoException(campo + " debe tener de " + min + " a " + max + " caracteres");
        }
        if (t.matches(".*[|\\r\\n\\t].*")) {
            throw new DatoInvalidoException(campo + " contiene caracteres no permitidos");
        }
        return t;
    }
    
    public String getValor() {
        return valor;
    }
}
