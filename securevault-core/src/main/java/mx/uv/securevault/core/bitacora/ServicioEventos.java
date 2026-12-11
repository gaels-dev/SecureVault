package mx.uv.securevault.core.bitacora;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import mx.uv.securevault.core.autenticacion.AutenticacionException;

public final class ServicioEventos {

    private static final Set<String> TIPOS_PERMITIDOS = new HashSet<>(Arrays.asList(
            "PING_DE_LA_MUERTE", "EXCESO_PETICIONES", "TRAMA_INVALIDA", "CANAL_INVALIDO"));

    private static final Pattern PROHIBIDOS = Pattern.compile("[|\\p{Cntrl}\\u0085\\u2028\\u2029]");

    private final Bitacora bitacora;

    public ServicioEventos(Bitacora bitacora) {
        this.bitacora = bitacora;
    }

    public JsonObject registrar(JsonObject d) throws AutenticacionException, SQLException {
        String tipo = texto(d, "tipo", 40);
        if (!TIPOS_PERMITIDOS.contains(tipo)) {
            bitacora.registrar("EVENTO_RECHAZADO", null, "Tipo de evento no permitido");
            throw new AutenticacionException("DATOS_INVALIDOS", "Tipo de evento no permitido");
        }
        String origen = texto(d, "origen", 64);
        String detalle = texto(d, "detalle", 300);
        bitacora.registrar(tipo, null, "Proxy: " + detalle + " (origen " + origen + ")");
        return new JsonObject();
    }

    private static String texto(JsonObject d, String campo, int maximo) throws AutenticacionException {
        JsonElement valor = d.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()) {
            throw new AutenticacionException("DATOS_INVALIDOS", "Falta el campo " + campo);
        }
        String t = valor.getAsString().trim();
        if (t.isEmpty() || t.length() > maximo || PROHIBIDOS.matcher(t).find()) {
            throw new AutenticacionException("DATOS_INVALIDOS", "El campo " + campo + " no es válido");
        }
        return t;
    }
}
