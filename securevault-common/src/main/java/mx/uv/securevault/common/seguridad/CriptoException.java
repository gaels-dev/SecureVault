package mx.uv.securevault.common.seguridad;

public class CriptoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CriptoException(String mensaje) {
        super(mensaje);
    }

    public CriptoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
