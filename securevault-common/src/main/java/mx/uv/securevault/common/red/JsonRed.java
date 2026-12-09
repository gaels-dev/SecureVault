package mx.uv.securevault.common.red;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class JsonRed {
    private static final Gson GSON = new Gson();

    private JsonRed() {
    }

    public static byte[] escribir(Object mensaje) {
        return GSON.toJson(mensaje).getBytes(StandardCharsets.UTF_8);
    }

    public static MensajeRed leerPing(byte[] contenido) throws IOException {
        JsonObject mensaje = leerObjeto(contenido);
        String id = leerTexto(mensaje, "idSolicitud");
        JsonObject datos = leerCampoObjeto(mensaje, "datos");
        if (!esPingV1(mensaje) || mensaje.size() != 4 || id.length() > 64 || datos.size() != 0) {
            throw new IOException("Petición PING inválida");
        }
        return new MensajeRed(id, TipoAccion.PING, datos);
    }

    public static RespuestaRed leerRespuestaPing(byte[] contenido, MensajeRed solicitud) throws IOException {
        JsonObject mensaje = leerObjeto(contenido);
        JsonElement ok = mensaje.get("ok");
        if (!esPingV1(mensaje) || !solicitud.getIdSolicitud().equals(leerTexto(mensaje, "idSolicitud"))
                || mensaje.size() != 5 || ok == null || !ok.isJsonPrimitive()
                || !ok.getAsJsonPrimitive().isBoolean()) {
            throw new IOException("Respuesta PING inválida");
        }
        if (ok.getAsBoolean()) {
            JsonObject datos = leerCampoObjeto(mensaje, "datos");
            leerTexto(datos, "mensaje");
            return RespuestaRed.exito(solicitud, datos);
        }
        JsonObject error = leerCampoObjeto(mensaje, "error");
        return RespuestaRed.error(solicitud, leerTexto(error, "codigo"), leerTexto(error, "mensaje"));
    }

    static JsonObject leerObjeto(byte[] contenido) throws IOException {
        String texto = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(contenido)).toString();
        try (JsonReader lector = new JsonReader(new StringReader(texto))) {
            JsonElement elemento = GSON.getAdapter(JsonElement.class).read(lector);
            if (!elemento.isJsonObject() || lector.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Se esperaba un objeto JSON");
            }
            return elemento.getAsJsonObject();
        }
    }

    static String leerTexto(JsonObject objeto, String nombre) throws IOException {
        JsonElement campo = objeto.get(nombre);
        if (campo == null || !campo.isJsonPrimitive() || !campo.getAsJsonPrimitive().isString()
                || campo.getAsString().trim().isEmpty()) {
            throw new IOException("Campo de texto inválido");
        }
        return campo.getAsString();
    }

    private static JsonObject leerCampoObjeto(JsonObject objeto, String nombre) throws IOException {
        JsonElement campo = objeto.get(nombre);
        if (campo == null || !campo.isJsonObject()) {
            throw new IOException("Campo JSON inválido");
        }
        return campo.getAsJsonObject();
    }

    private static boolean esPingV1(JsonObject mensaje) throws IOException {
        JsonElement version = mensaje.get("version");
        return version != null && version.isJsonPrimitive() && version.getAsJsonPrimitive().isNumber()
                && "1".equals(version.getAsString()) && TipoAccion.PING.name().equals(leerTexto(mensaje, "accion"));
    }
}
