package mx.uv.securevault.common.red;

import com.google.gson.JsonObject;
import java.util.Objects;

public final class RespuestaRed {
    private final int version;
    private final String idSolicitud;
    private final TipoAccion accion;
    private final boolean ok;
    private final JsonObject datos;
    private final ErrorRed error;

    private RespuestaRed(MensajeRed solicitud, JsonObject datos, ErrorRed error) {
        this.version = solicitud.getVersion();
        this.idSolicitud = solicitud.getIdSolicitud();
        this.accion = solicitud.getAccion();
        this.ok = error == null;
        this.datos = datos;
        this.error = error;
    }

    public static RespuestaRed exito(MensajeRed solicitud, JsonObject datos) {
        return new RespuestaRed(solicitud, Objects.requireNonNull(datos, "datos").deepCopy(), null);
    }

    public static RespuestaRed error(MensajeRed solicitud, String codigo, String mensaje) {
        return new RespuestaRed(solicitud, null, new ErrorRed(codigo, mensaje));
    }

    public int getVersion() {
        return version;
    }

    public String getIdSolicitud() {
        return idSolicitud;
    }

    public TipoAccion getAccion() {
        return accion;
    }

    public boolean isOk() {
        return ok;
    }

    public JsonObject getDatos() {
        return datos == null ? null : datos.deepCopy();
    }

    public ErrorRed getError() {
        return error;
    }

    public static final class ErrorRed {
        private final String codigo;
        private final String mensaje;

        private ErrorRed(String codigo, String mensaje) {
            this.codigo = Objects.requireNonNull(codigo, "codigo");
            this.mensaje = Objects.requireNonNull(mensaje, "mensaje");
        }

        public String getCodigo() {
            return codigo;
        }

        public String getMensaje() {
            return mensaje;
        }
    }
}
