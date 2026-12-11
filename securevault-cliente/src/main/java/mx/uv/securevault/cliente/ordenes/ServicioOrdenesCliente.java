package mx.uv.securevault.cliente.ordenes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.configuracion.ConfiguracionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.PeticionConSecretos;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;

/**
 *
 * @author gaels
 */
public final class ServicioOrdenesCliente {
    private final ClienteSeguro cliente;

    public ServicioOrdenesCliente() {
        cliente = null;
    }

    public ServicioOrdenesCliente(ClienteSeguro cliente) {
        this.cliente = cliente;
    }

    public int registrar(SesionCliente sesion, SolicitudOrden solicitud)
            throws IOException, OperacionException {
        comprobarSesion(sesion, solicitud);
        try (PeticionConSecretos peticion = new PeticionConSecretos(solicitud.getIdSolicitud(),
                TipoAccion.REGISTRAR_ORDEN, solicitud.datosRegistro())) {
            sesion.autorizar(peticion);
            ClienteSeguro conexion = cliente;
            if (conexion == null) {
                conexion = ConfiguracionCliente.actual().crearConexion();
            }
            RespuestaRed respuesta = conexion.enviar(peticion);
            int idOrden = leerResultado(respuesta);
            return idOrden;
        } catch (IllegalStateException ex) {
            if (sesion.expirada()) {
                throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
            }
            throw new OperacionException("DATOS_INVALIDOS", "Revisa y firma nuevamente la orden.");
        }
    }

    private void comprobarSesion(SesionCliente sesion, SolicitudOrden solicitud)
            throws OperacionException {
        if (sesion == null || sesion.expirada()) {
            throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
        }
        if (solicitud == null || sesion.getRol() != RolCliente.OPERADOR
                || solicitud.getOperadorId() != sesion.getIdUsuario()) {
            throw new OperacionException("ACCESO_DENEGADO", "La solicitud debe pertenecer al Operador conectado.");
        }
    }

    private int leerResultado(RespuestaRed respuesta) throws OperacionException {
        if (respuesta == null) {
            throw respuestaInvalida();
        }
        if (!respuesta.isOk()) {
            RespuestaRed.ErrorRed error = respuesta.getError();
            if (error == null || error.getCodigo() == null || error.getMensaje() == null
                    || error.getMensaje().trim().isEmpty()) {
                throw respuestaInvalida();
            }
            throw new OperacionException(error.getCodigo(), error.getMensaje());
        }
        JsonObject datos = respuesta.getDatos();
        JsonElement campo = null;
        if (datos != null) {
            campo = datos.get("idOrden");
        }
        if (campo == null || !campo.isJsonPrimitive() || !campo.getAsJsonPrimitive().isNumber()) {
            throw respuestaInvalida();
        }
        try {
            int idOrden = campo.getAsBigDecimal().intValueExact();
            if (idOrden < 1) {
                throw respuestaInvalida();
            }
            return idOrden;
        } catch (ArithmeticException | NumberFormatException ex) {
            throw respuestaInvalida();
        }
    }

    private OperacionException respuestaInvalida() {
        OperacionException error = new OperacionException("RESPUESTA_INVALIDA",
                "No se recibió una confirmación válida del registro.");
        return error;
    }
}
