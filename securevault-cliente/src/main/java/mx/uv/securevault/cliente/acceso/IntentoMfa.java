package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.DatosRespuesta;
import java.util.Arrays;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.PeticionConSecretos;

/**
 *
 * @author gaels
 */
public final class IntentoMfa implements AutoCloseable {
    private final char[] token;
    private final String correoOculto;
    private final long vence;
    private boolean cerrado;

    public IntentoMfa(JsonObject datos) throws OperacionException {
        correoOculto = DatosRespuesta.texto(datos, "correoOculto");
        vence = DatosRespuesta.vencimiento(datos);
        token = DatosRespuesta.texto(datos, "tokenMfa").toCharArray();
        datos.remove("tokenMfa");
    }

    public String getCorreoOculto() {
        return correoOculto;
    }

    public long segundosRestantes() {
        long segundos = 0;
        if (!cerrado) {
            segundos = Math.max(0, (vence - System.currentTimeMillis() + 999) / 1000);
        }
        return segundos;
    }

    public void autorizar(PeticionConSecretos peticion, char[] codigo) throws OperacionException {
        if (segundosRestantes() == 0) {
            throw new OperacionException("CODIGO_EXPIRADO", "El código expiró. Solicita uno nuevo.");
        }
        if (codigo == null || codigo.length != 6) {
            throw new OperacionException("DATOS_INVALIDOS", "Ingresa los seis dígitos del código.");
        }
        for (char digito : codigo) {
            if (digito < '0' || digito > '9') {
                throw new OperacionException("DATOS_INVALIDOS", "El código solo admite dígitos.");
            }
        }
        peticion.agregar("tokenMfa", copiarToken());
        peticion.agregar("codigo", codigo);
    }

    char[] copiarToken() {
        char[] copia = token.clone();
        return copia;
    }

    @Override
    public void close() {
        Arrays.fill(token, '\0');
        cerrado = true;
    }
}
