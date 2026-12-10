package mx.uv.securevault.cliente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import javafx.application.Application;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;

public final class SecurevaultCliente {
    private SecurevaultCliente() {
    }

    public static void main(String[] args) {
        if (args.length == 1 && "--ping".equals(args[0])) {
            probarDesdeConsola();
        } else {
            Application.launch(VentanaLogin.class, args);
        }
    }

    static RespuestaRed enviarPing() throws IOException {
        return ClienteSeguro.desdeArchivo().enviar(MensajeRed.ping());
    }

    static String mensajeDe(RespuestaRed respuesta) {
        final String MENSAJE_DEFECTO = "El servidor devolvió una respuesta incompleta o inválida.";

        if (respuesta == null) {
            return MENSAJE_DEFECTO;
        }

        String mensajeRecibido = extraerMensaje(respuesta);
        if (mensajeRecibido != null && !mensajeRecibido.trim().isEmpty()) {
            return mensajeRecibido;
        }
        return MENSAJE_DEFECTO;
    }

    private static String extraerMensaje(RespuestaRed respuesta) {
        if (!respuesta.isOk()) {
            RespuestaRed.ErrorRed error = respuesta.getError();
            if (error != null) {
                return error.getMensaje();
            }
            return null;
        }

        JsonObject datos = respuesta.getDatos();
        if (datos == null) {
            return null;
        }

        JsonElement campo = datos.get("mensaje");
        if (campo != null && campo.isJsonPrimitive() && campo.getAsJsonPrimitive().isString()) {
            return campo.getAsString();
        }
        return null;
    }

    private static void probarDesdeConsola() {
        try {
            RespuestaRed respuesta = enviarPing();
            if (!respuesta.isOk()) {
                System.err.println(respuesta.getError().getCodigo() + " - " + mensajeDe(respuesta));
                System.exit(1);
            }
            System.out.println(mensajeDe(respuesta) + " - " + respuesta.getIdSolicitud());
        } catch (IOException ex) {
            System.err.println("No se pudo completar la conexión con el proxy");
            System.exit(1);
        }
    }
}
