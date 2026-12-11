package mx.uv.securevault.cliente.acceso;

/**
 *
 * @author gaels
 */
public final class AccesoException extends Exception {
    private final String codigo;

    AccesoException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }
}
