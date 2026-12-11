package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.RespuestaRed;

/**
 *
 * @author gaels
 */
final class DatosAcceso {
    private DatosAcceso() {
    }

    static JsonObject comprobar(RespuestaRed respuesta) throws OperacionException {
        if (respuesta == null) {
            throw invalida();
        }
        if (!respuesta.isOk()) {
            RespuestaRed.ErrorRed error = respuesta.getError();
            if (error == null) {
                throw invalida();
            }
            throw new OperacionException(error.getCodigo(), error.getMensaje());
        }
        JsonObject datos = respuesta.getDatos();
        if (datos == null) {
            throw invalida();
        }
        return datos;
    }

    static String texto(JsonObject datos, String campo) throws OperacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()) {
            throw invalida();
        }
        String texto = valor.getAsString();
        if (texto.trim().isEmpty() || texto.length() > 8192) {
            throw invalida();
        }
        return texto;
    }

    static int entero(JsonObject datos, String campo) throws OperacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isNumber()) {
            throw invalida();
        }
        try {
            int numero = valor.getAsBigDecimal().intValueExact();
            if (numero <= 0) {
                throw invalida();
            }
            return numero;
        } catch (ArithmeticException | NumberFormatException ex) {
            throw invalida();
        }
    }

    static long vencimiento(JsonObject datos) throws OperacionException {
        int segundos = entero(datos, "expiraEnSegundos");
        if (segundos > 86400) {
            throw invalida();
        }
        long vence = System.currentTimeMillis() + segundos * 1000L;
        return vence;
    }

    static OperacionException invalida() {
        return new OperacionException("RESPUESTA_INVALIDA", "El servidor devolvió una respuesta incompleta o inválida.");
    }
}
