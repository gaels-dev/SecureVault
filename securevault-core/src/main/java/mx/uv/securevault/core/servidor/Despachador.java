package mx.uv.securevault.core.servidor;

import com.google.gson.JsonObject;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;

/**
 *
 * @author leslie
 */
final class Despachador {

    RespuestaRed atender(MensajeRed peticion) {
        switch (peticion.getAccion()) {
            case PING:
                JsonObject datos = new JsonObject();
                datos.addProperty("mensaje", "Servidor disponible");
                return RespuestaRed.exito(peticion, datos);
            default:
                return RespuestaRed.error(peticion, "ACCION_NO_SOPORTADA", 
                        "Operación no disponible");
        }
    }
}
