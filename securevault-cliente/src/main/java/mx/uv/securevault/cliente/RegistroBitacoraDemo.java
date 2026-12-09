package mx.uv.securevault.cliente;

import java.time.Instant;

final class RegistroBitacoraDemo {
    private final Instant fecha = Instant.now();
    private final String usuario;
    private final String accion;
    private final OrdenDemo.Estado resultado;

    RegistroBitacoraDemo(String usuario, String accion, OrdenDemo.Estado resultado) {
        this.usuario = usuario;
        this.accion = accion;
        this.resultado = resultado;
    }

    Instant fecha() {
        return fecha;
    }

    String usuario() {
        return usuario;
    }

    String accion() {
        return accion;
    }

    String resultado() {
        return resultado.name();
    }
}
