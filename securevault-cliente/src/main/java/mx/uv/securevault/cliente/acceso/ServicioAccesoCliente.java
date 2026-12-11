package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import mx.uv.securevault.cliente.util.DatosRespuesta;
import java.io.IOException;
import mx.uv.securevault.cliente.configuracion.ConfiguracionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.PeticionConSecretos;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class ServicioAccesoCliente {
    private final ClienteSeguro cliente;

    public ServicioAccesoCliente() {
        cliente = null;
    }

    public ServicioAccesoCliente(ClienteSeguro cliente) {
        this.cliente = cliente;
    }

    public RespuestaRed probarConexion() throws IOException {
        try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.PING, new JsonObject())) {
            RespuestaRed respuesta = enviar(peticion);
            return respuesta;
        }
    }

    public IntentoMfa iniciar(String usuario, char[] contrasenia) throws IOException, OperacionException {
        try {
            if (usuario == null || usuario.trim().isEmpty() || usuario.length() > 30
                    || contrasenia == null || contrasenia.length == 0 || contrasenia.length > 128) {
                throw new OperacionException("DATOS_INVALIDOS", "Completa el usuario y la contraseña.");
            }
            JsonObject datos = new JsonObject();
            datos.addProperty("usuario", usuario.trim());
            try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.LOGIN, datos)) {
                peticion.agregar("contrasena", contrasenia);
                RespuestaRed respuesta = enviar(peticion);
                JsonObject recibidos = DatosRespuesta.comprobar(respuesta);
                IntentoMfa intento = new IntentoMfa(recibidos);
                return intento;
            }
        } finally {
            Memoria.limpiar(contrasenia);
        }
    }

    public SesionCliente verificar(IntentoMfa intento, char[] codigo) throws IOException, OperacionException {
        try {
            if (intento == null || !codigoValido(codigo)) {
                throw new OperacionException("DATOS_INVALIDOS", "Ingresa los seis dígitos del código.");
            }
            try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.VERIFICAR_MFA, new JsonObject())) {
                peticion.agregar("tokenMfa", intento.copiarToken());
                peticion.agregar("codigo", codigo);
                RespuestaRed respuesta = enviar(peticion);
                JsonObject recibidos = DatosRespuesta.comprobar(respuesta);
                SesionCliente sesion = new SesionCliente(recibidos);
                intento.close();
                return sesion;
            }
        } finally {
            Memoria.limpiar(codigo);
        }
    }

    public String cerrar(SesionCliente sesion) {
        try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.LOGOUT, new JsonObject())) {
            peticion.agregar("token", sesion.copiarToken());
            DatosRespuesta.comprobar(enviar(peticion));
            return "Sesión cerrada.";
        } catch (OperacionException ex) {
            if ("TOKEN_EXPIRADO".equals(ex.getCodigo()) || "TOKEN_REVOCADO".equals(ex.getCodigo())
                    || "TOKEN_INVALIDO".equals(ex.getCodigo())) {
                return "Sesión cerrada en este equipo.";
            }
            return cierreSinConfirmar();
        } catch (IOException | RuntimeException ex) {
            return cierreSinConfirmar();
        } finally {
            sesion.close();
        }
    }

    private RespuestaRed enviar(PeticionConSecretos peticion) throws IOException {
        ClienteSeguro conexion = cliente;
        if (conexion == null) {
            conexion = ConfiguracionCliente.actual().crearConexion();
        }
        RespuestaRed respuesta = conexion.enviar(peticion);
        return respuesta;
    }

    private boolean codigoValido(char[] codigo) {
        if (codigo == null || codigo.length != 6) {
            return false;
        }
        for (char digito : codigo) {
            if (digito < '0' || digito > '9') {
                return false;
            }
        }
        return true;
    }

    private String cierreSinConfirmar() {
        return "Sesión cerrada en este equipo; no se pudo confirmar la revocación en el servidor.";
    }
}
