package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import java.util.Arrays;

/**
 *
 * @author gaels
 */
public final class SesionCliente implements AutoCloseable {
    private final int idUsuario;
    private final String usuario;
    private final RolCliente rol;
    private final long vence;
    private final char[] token;
    private boolean cerrada;

    public SesionCliente(JsonObject datos) throws AccesoException {
        idUsuario = DatosAcceso.entero(datos, "idUsuario");
        usuario = DatosAcceso.texto(datos, "usuario");
        vence = DatosAcceso.vencimiento(datos);
        try {
            rol = RolCliente.valueOf(DatosAcceso.texto(datos, "rol"));
        } catch (IllegalArgumentException ex) {
            throw DatosAcceso.invalida();
        }
        token = DatosAcceso.texto(datos, "token").toCharArray();
        datos.remove("token");
    }

    public int getIdUsuario() {
        return idUsuario;
    }

    public String getUsuario() {
        return usuario;
    }

    public RolCliente getRol() {
        return rol;
    }

    synchronized char[] copiarToken() {
        char[] copia = token.clone();
        return copia;
    }

    public synchronized boolean expirada() {
        boolean expirada = cerrada || System.currentTimeMillis() >= vence;
        return expirada;
    }

    @Override
    public synchronized void close() {
        Arrays.fill(token, '\0');
        cerrada = true;
    }
}
