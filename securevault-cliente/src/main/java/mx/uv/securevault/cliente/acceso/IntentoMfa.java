package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.DatosRespuesta;
import java.util.Arrays;
import mx.uv.securevault.cliente.util.OperacionException;

/**
 *
 * @author gaels
 */
public final class IntentoMfa implements AutoCloseable {
    private final char[] token;
    private final String correoOculto;
    private final long vence;

    IntentoMfa(JsonObject datos) throws OperacionException {
        correoOculto = DatosRespuesta.texto(datos, "correoOculto");
        vence = DatosRespuesta.vencimiento(datos);
        token = DatosRespuesta.texto(datos, "tokenMfa").toCharArray();
        datos.remove("tokenMfa");
    }

    public String getCorreoOculto() {
        return correoOculto;
    }

    public long segundosRestantes() {
        long segundos = Math.max(0, (vence - System.currentTimeMillis() + 999) / 1000);
        return segundos;
    }

    char[] copiarToken() {
        char[] copia = token.clone();
        return copia;
    }

    @Override
    public void close() {
        Arrays.fill(token, '\0');
    }
}
