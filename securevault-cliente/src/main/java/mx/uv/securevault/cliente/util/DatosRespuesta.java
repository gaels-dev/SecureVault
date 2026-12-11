package mx.uv.securevault.cliente.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import mx.uv.securevault.common.red.RespuestaRed;

/**
 *
 * @author gaels
 */
public final class DatosRespuesta {
    private DatosRespuesta() {
    }

    public static JsonObject comprobar(RespuestaRed respuesta) throws OperacionException {
        if (respuesta == null) {
            throw invalida();
        }
        if (!respuesta.isOk()) {
            RespuestaRed.ErrorRed error = respuesta.getError();
            if (error == null || error.getCodigo() == null || error.getMensaje() == null
                    || error.getCodigo().trim().isEmpty() || error.getMensaje().trim().isEmpty()) {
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

    public static String texto(JsonObject datos, String campo) throws OperacionException {
        String texto = texto(datos, campo, 8192);
        return texto;
    }

    public static String texto(JsonObject datos, String campo, int maximo) throws OperacionException {
        JsonElement valor = null;
        if (datos != null) {
            valor = datos.get(campo);
        }
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()) {
            throw invalida();
        }
        String texto = valor.getAsString();
        if (texto.trim().isEmpty() || texto.length() > maximo) {
            throw invalida();
        }
        return texto;
    }

    public static int entero(JsonObject datos, String campo) throws OperacionException {
        try {
            int numero = Math.toIntExact(enteroLargo(datos, campo));
            return numero;
        } catch (ArithmeticException ex) {
            throw invalida();
        }
    }

    public static long enteroLargo(JsonObject datos, String campo) throws OperacionException {
        JsonElement valor = null;
        if (datos != null) {
            valor = datos.get(campo);
        }
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isNumber()) {
            throw invalida();
        }
        try {
            long numero = valor.getAsBigDecimal().longValueExact();
            if (numero <= 0) {
                throw invalida();
            }
            return numero;
        } catch (ArithmeticException | NumberFormatException ex) {
            throw invalida();
        }
    }

    public static long vencimiento(JsonObject datos) throws OperacionException {
        int segundos = entero(datos, "expiraEnSegundos");
        if (segundos > 86400) {
            throw invalida();
        }
        long vence = System.currentTimeMillis() + segundos * 1000L;
        return vence;
    }

    public static OperacionException invalida() {
        return new OperacionException("RESPUESTA_INVALIDA", "El servidor devolvió una respuesta incompleta o inválida.");
    }

    public static JsonObject objeto(JsonElement elemento) throws OperacionException {
        if (elemento == null || !elemento.isJsonObject()) {
            throw invalida();
        }
        return elemento.getAsJsonObject();
    }

    public static JsonArray arreglo(JsonObject datos, String nombre) throws OperacionException {
        JsonElement valor = datos.get(nombre);
        if (valor == null || !valor.isJsonArray()) {
            throw invalida();
        }
        return valor.getAsJsonArray();
    }

    public static String textoOpcional(JsonObject datos, String campo) throws OperacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()
                || valor.getAsString().length() > 8192) {
            throw invalida();
        }
        return valor.getAsString();
    }

    public static boolean booleano(JsonObject datos, String campo) throws OperacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isBoolean()) {
            throw invalida();
        }
        return valor.getAsBoolean();
    }
}
