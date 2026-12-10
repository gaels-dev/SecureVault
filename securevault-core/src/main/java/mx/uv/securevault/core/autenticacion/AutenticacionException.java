package mx.uv.securevault.core.autenticacion;

/**
 *
 * @author leslie
 */
public final class AutenticacionException extends Exception {
    private final String codigo;
    
    public AutenticacionException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }
}
