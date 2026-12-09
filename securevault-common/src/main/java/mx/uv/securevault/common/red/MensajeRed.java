package mx.uv.securevault.common.red;

import com.google.gson.JsonObject;
import java.util.Objects;
import java.util.UUID;

public final class MensajeRed {
    private final int version;
    private final String idSolicitud;
    private final TipoAccion accion;
    private final JsonObject datos;

    public MensajeRed(String idSolicitud, TipoAccion accion, JsonObject datos) {
        this.version = 1;
        this.idSolicitud = Objects.requireNonNull(idSolicitud, "idSolicitud");
        this.accion = Objects.requireNonNull(accion, "accion");
        this.datos = Objects.requireNonNull(datos, "datos").deepCopy();
    }

    public static MensajeRed ping() {
        return new MensajeRed(UUID.randomUUID().toString(), TipoAccion.PING, new JsonObject());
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

    public JsonObject getDatos() {
        return datos.deepCopy();
    }
}
