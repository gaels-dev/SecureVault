package mx.uv.securevault.consola;

import java.io.IOException;

public final class RechazoSeguridad extends IOException {

    private static final long serialVersionUID = 1L;

    private final String tipo;

    public RechazoSeguridad(String tipo, String detalle) {
        super(detalle);
        this.tipo = tipo;
    }

    public String getTipo() {
        return tipo;
    }
}
