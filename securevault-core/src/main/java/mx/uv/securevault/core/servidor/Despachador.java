package mx.uv.securevault.core.servidor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.sql.SQLException;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.ServicioAutenticacion;

/**
 *
 * @author leslie
 */
public final class Despachador {
    private final ServicioAutenticacion autenticacion;

    public Despachador(ServicioAutenticacion autenticacion) {
        this.autenticacion = autenticacion;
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
