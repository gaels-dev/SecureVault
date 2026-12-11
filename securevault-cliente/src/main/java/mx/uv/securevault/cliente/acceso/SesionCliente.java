package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.DatosRespuesta;
import java.util.Arrays;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.PeticionConSecretos;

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

    public SesionCliente(JsonObject datos) throws OperacionException {
        idUsuario = DatosRespuesta.entero(datos, "idUsuario");
        usuario = DatosRespuesta.texto(datos, "usuario");
        vence = DatosRespuesta.vencimiento(datos);
        try {
            rol = RolCliente.valueOf(DatosRespuesta.texto(datos, "rol"));
        } catch (IllegalArgumentException ex) {
            throw DatosRespuesta.invalida();
        }
        token = DatosRespuesta.texto(datos, "token").toCharArray();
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

    public synchronized void autorizar(PeticionConSecretos peticion) {
        if (expirada()) {
            throw new IllegalStateException("La sesión expiró.");
        }
        peticion.agregar("token", token.clone());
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
