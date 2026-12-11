package mx.uv.securevault.cliente;

final class AccesoException extends Exception {
    private final String codigo;

    AccesoException(String codigo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
    }

    String getCodigo() {
        return codigo;
    }
}
