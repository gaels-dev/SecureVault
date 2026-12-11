package mx.uv.securevault.core.ordenes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Base64;
import mx.uv.securevault.core.dominio.DatoInvalidoException;

/**
 *
 * @author leslie
 */
final class CamposJson {

    private CamposJson() {
    }

    static String texto(JsonObject d, String campo) throws DatoInvalidoException {
        JsonElement e = d.get(campo);
        if (e == null || !e.isJsonPrimitive()) {
            throw new DatoInvalidoException("Falta el campo " + campo);
        }
        return e.getAsString();
    }

    static int entero(JsonObject d, String campo) throws DatoInvalidoException {
        try {
            return Integer.parseInt(texto(d, campo));
        } catch (NumberFormatException e) {
            throw new DatoInvalidoException("El campo " + campo + " debe ser un número");
        }
    }

    static byte[] base64(String texto, String campo) throws DatoInvalidoException {
        try {
            return Base64.getDecoder().decode(texto);
        } catch (IllegalArgumentException e) {
            throw new DatoInvalidoException("El campo " + campo + " no está en Base64");
        }
    }
}
