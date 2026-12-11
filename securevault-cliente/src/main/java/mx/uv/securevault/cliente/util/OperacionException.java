package mx.uv.securevault.cliente.util;

/**
 *
 * @author gaels
 */
public final class OperacionException extends Exception {
    private final String codigo;

    public OperacionException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    public String getCodigo() {
        return codigo;
    }

    public boolean esSesionInvalida() {
        boolean invalida = "TOKEN_EXPIRADO".equals(codigo) || "TOKEN_REVOCADO".equals(codigo)
                || "TOKEN_INVALIDO".equals(codigo) || "SESION_INVALIDA".equals(codigo)
                || "ACCESO_DENEGADO".equals(codigo) || "SIN_PERMISO".equals(codigo);
        return invalida;
    }

    public boolean requiereCorreccion() {
        boolean corregible = "DATOS_INVALIDOS".equals(codigo) || "FIRMA_INVALIDA".equals(codigo);
        return corregible;
    }
}
