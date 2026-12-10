package mx.uv.securevault.core.servidor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.sql.SQLException;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.ServicioAutenticacion;
import mx.uv.securevault.core.autenticacion.ServicioSesiones;

/**
 *
 * @author leslie
 */
public final class Despachador {

    private final ServicioAutenticacion autenticacion;
    private final ServicioSesiones sesiones;

    public Despachador(ServicioAutenticacion autenticacion, ServicioSesiones sesiones) {
        this.autenticacion = autenticacion;
        this.sesiones = sesiones;
    }

    RespuestaRed atender(MensajeRed peticion) {
        JsonObject datos = peticion.getDatos();
        try {
            switch (peticion.getAccion()) {
                case PING:
                    JsonObject pong = new JsonObject();
                    pong.addProperty("mensaje", "Servidor disponible");
                    return RespuestaRed.exito(peticion, pong);
                case LOGIN:
                    return RespuestaRed.exito(peticion, autenticacion.login(
                            texto(datos, "usuario"), texto(datos, "contrasena")));
                case VERIFICAR_MFA:
                    return RespuestaRed.exito(peticion, autenticacion.verificarMfa(
                            texto(datos, "tokenMfa"), texto(datos, "codigo")));
                case LOGOUT:
                    sesiones.cerrar(texto(datos, "token"));
                    return RespuestaRed.exito(peticion, new JsonObject());
                default:
                    return RespuestaRed.error(peticion, "ACCION_NO_SOPORTADA", "Operación no disponible");
            }
        } catch (AutenticacionException e) {
            return RespuestaRed.error(peticion, e.getCodigo(), e.getMessage());
        } catch (SQLException e) {
            return RespuestaRed.error(peticion, "ERROR_INTERNO", "No se pudo procesar la solicitud");
        }
    }

    private static String texto(JsonObject datos, String campo) throws AutenticacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()
                || valor.getAsString().isEmpty()) {
            throw new AutenticacionException("DATOS_INVALIDOS", "Faltan datos en la solicitud");
        }
        return valor.getAsString();
    }
}
