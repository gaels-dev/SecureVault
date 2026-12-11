package mx.uv.securevault.core.servidor;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.sql.SQLException;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.ServicioAutenticacion;
import mx.uv.securevault.core.autenticacion.ServicioSesiones;
import mx.uv.securevault.core.autenticacion.Sesion;
import mx.uv.securevault.core.auditoria.ServicioAuditoria;
import mx.uv.securevault.core.bitacora.ServicioEventos;
import mx.uv.securevault.core.ordenes.ServicioDecisiones;
import mx.uv.securevault.core.ordenes.ServicioOrdenes;

/**
 *
 * @author leslie
 */
public final class Despachador {

    private final ServicioAutenticacion autenticacion;
    private final ServicioSesiones sesiones;
    private final ServicioOrdenes ordenes;
    private final ServicioDecisiones decisiones;
    private final ServicioAuditoria auditoria;
    private final ServicioEventos eventos;

    public Despachador(ServicioAutenticacion autenticacion, ServicioSesiones sesiones, ServicioOrdenes ordenes,
            ServicioDecisiones decisiones, ServicioAuditoria auditoria, ServicioEventos eventos) {
        this.autenticacion = autenticacion;
        this.sesiones = sesiones;
        this.ordenes = ordenes;
        this.decisiones = decisiones;
        this.auditoria = auditoria;
        this.eventos = eventos;
    }

    RespuestaRed atender(MensajeRed peticion) {
        JsonObject datos = peticion.getDatos();
        try {
            switch (peticion.getAccion()) {
                case PING:
                    JsonObject pong = new JsonObject();
                    pong.addProperty("mensaje", "Servidor disponible");
                    return RespuestaRed.exito(peticion, pong);
                case LOGIN:
                    return RespuestaRed.exito(peticion, autenticacion.login(
                            texto(datos, "usuario"), texto(datos, "contrasena")));
                case VERIFICAR_MFA:
                    return RespuestaRed.exito(peticion, autenticacion.verificarMfa(
                            texto(datos, "tokenMfa"), texto(datos, "codigo")));
                case LOGOUT:
                    sesiones.cerrar(texto(datos, "token"));
                    return RespuestaRed.exito(peticion, new JsonObject());
                case REGISTRAR_ORDEN: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "OPERADOR");
                    return RespuestaRed.exito(peticion, ordenes.registrar(s, datos, peticion.getIdSolicitud()));
                }
                case LISTAR_ORDENES: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, ordenes.listar());
                }
                case DETALLE_ORDEN: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, ordenes.detalle(s, datos));
                }
                case DESCARGAR_DOCUMENTO: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, ordenes.descargar(s, datos));
                }
                case SOLICITAR_MFA_OPERACION: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, decisiones.solicitarMfa(s, datos));
                }
                case APROBAR_ORDEN: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, decisiones.resolver(s, datos, "APROBADA"));
                }
                case RECHAZAR_ORDEN: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "SUPERVISOR");
                    return RespuestaRed.exito(peticion, decisiones.resolver(s, datos, "RECHAZADA"));
                }
                case CONSULTAR_BITACORA: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "OFICIAL_SEGURIDAD");
                    return RespuestaRed.exito(peticion, auditoria.consultar());
                }
                case EJECUTAR_AUDITORIA: {
                    Sesion s = sesiones.validar(texto(datos, "token"));
                    sesiones.exigirRol(s, "OFICIAL_SEGURIDAD");
                    return RespuestaRed.exito(peticion, auditoria.ejecutar(s));
                }
                case EVENTO_SEGURIDAD:
                    return RespuestaRed.exito(peticion, eventos.registrar(datos));
                default:
                    return RespuestaRed.error(peticion, "ACCION_NO_SOPORTADA", "Operación no disponible");
            }
        } catch (AutenticacionException e) {
            return RespuestaRed.error(peticion, e.getCodigo(), e.getMessage());
        } catch (SQLException e) {
            return RespuestaRed.error(peticion, "ERROR_INTERNO", "No se pudo procesar la solicitud");
        }
    }

    private static String texto(JsonObject datos, String campo) throws AutenticacionException {
        JsonElement valor = datos.get(campo);
        if (valor == null || !valor.isJsonPrimitive() || !valor.getAsJsonPrimitive().isString()
                || valor.getAsString().isEmpty()) {
            throw new AutenticacionException("DATOS_INVALIDOS", "Faltan datos en la solicitud");
        }
        return valor.getAsString();
    }
}
