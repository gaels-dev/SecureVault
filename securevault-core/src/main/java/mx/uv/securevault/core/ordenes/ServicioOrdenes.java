
package mx.uv.securevault.core.ordenes;

import com.google.gson.JsonObject;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Base64;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.Sesion;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.dominio.DatoInvalidoException;
import mx.uv.securevault.core.seguridad.VerificadorFirmas;

/**
 *
 * @author leslie
 */
public final class ServicioOrdenes {

    private static final String FORMATO_UUID =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    private final OrdenDAO dao;
    private final Bitacora bitacora;
    private final RevisionOrden revision;

    public ServicioOrdenes(OrdenDAO dao, Bitacora bitacora) {
        this.dao = dao;
        this.bitacora = bitacora;
        this.revision = new RevisionOrden(dao);
    }
    
    public JsonObject registrar(Sesion s, JsonObject d, String idSolicitud) throws AutenticacionException {
        if (idSolicitud == null || !idSolicitud.matches(FORMATO_UUID)) {
            throw new AutenticacionException("DATOS_INVALIDOS", "Identificador de solicitud inválido");
        }
        try {
            OrdenDAO.SolicitudPrevia previa = dao.buscarPorSolicitud(idSolicitud);
            if (previa != null) {
                return mismaSolicitud(s, d, previa);
            }
            final NuevaOrden orden;
            try {
                orden = NuevaOrden.desdeJson(d);
            } catch (DatoInvalidoException e) {
                registrarEvento("ORDEN_DATOS_INVALIDOS", s.getIdUsuario(), e.getMessage());
                throw new AutenticacionException("DATOS_INVALIDOS", e.getMessage());
            }
            PublicKey llave = VerificadorFirmas.llavePublica(dao.llavePublica(s.getIdUsuario()));
            if (!VerificadorFirmas.firmaValida(llave, orden.cadenaFirmada(s.getIdUsuario()), orden.getFirma())) {
                registrarEvento("FIRMA_INVALIDA", s.getIdUsuario(), "Orden rechazada: la firma no coincide");
                throw new AutenticacionException("FIRMA_INVALIDA", "La firma no corresponde a los datos de la orden");
            }
            final int idOperador = s.getIdUsuario();
            try {
                int idOrden = bitacora.conEvento("SOLICITUD_REGISTRADA", idOperador,
                        con -> dao.guardar(con, idOperador, idSolicitud, orden),
                        id -> "Orden " + id + " con " + orden.getHashes().size() + " documento(s)");
                return respuestaId(idOrden);
            } catch (SQLIntegrityConstraintViolationException e) {
                OrdenDAO.SolicitudPrevia concurrente = dao.buscarPorSolicitud(idSolicitud);
                if (concurrente == null) {
                    throw e;
                }
                return mismaSolicitud(s, d, concurrente);
            }
        } catch (SQLException | GeneralSecurityException e) {
            throw interno(e);
        }
    }

    private JsonObject mismaSolicitud(Sesion s, JsonObject d, OrdenDAO.SolicitudPrevia previa)
            throws AutenticacionException {
        byte[] firma;
        try {
            firma = CamposJson.base64(CamposJson.texto(d, "firma"), "firma");
        } catch (DatoInvalidoException e) {
            firma = null;
        }
        if (previa.idOperador != s.getIdUsuario() || firma == null
                || !MessageDigest.isEqual(previa.firma, firma)) {
            registrarEvento("SOLICITUD_DUPLICADA", s.getIdUsuario(),
                    "idSolicitud repetido con otros datos (orden " + previa.idOrden + ")");
            throw new AutenticacionException("SOLICITUD_DUPLICADA",
                    "El identificador de la solicitud ya se usó con otros datos");
        }
        return respuestaId(previa.idOrden);
    }
    
    public JsonObject listar() throws AutenticacionException {
        try {
            JsonObject r = new JsonObject();
            r.add("ordenes", dao.listar());
            return r;
        } catch (SQLException e) {
            throw interno(e);
        }
    }

    public JsonObject detalle(Sesion s, JsonObject d) throws AutenticacionException {
        int idOrden = leerEntero(d, "idOrden");
        try {
            JsonObject orden = dao.detalle(idOrden);
            if (orden == null) {
                throw new AutenticacionException("ORDEN_NO_ENCONTRADA", "La orden no existe");
            }
            String falla = revision.fallaOperador(dao.cargar(idOrden));
            orden.addProperty("firmaOperadorValida", falla == null);
            orden.addProperty("motivoFirma", falla == null ? "" : falla);
            if (falla != null) {
                registrarEvento("ORDEN_ALTERADA", s.getIdUsuario(), "Orden " + idOrden + ": " + falla);
            }
            return orden;
        } catch (GeneralSecurityException e) {
            registrarEvento("ORDEN_ALTERADA", s.getIdUsuario(), "Orden " + idOrden + ": datos cifrados alterados");
            throw new AutenticacionException("ORDEN_ALTERADA", "Los datos de la orden fueron modificados");
        } catch (SQLException e) {
            throw interno(e);
        }
    }

    public JsonObject descargar(Sesion s, JsonObject d) throws AutenticacionException {
        int idDocumento = leerEntero(d, "idDocumento");
        try {
            OrdenDAO.DocumentoGuardado doc = dao.documento(idDocumento);
            if (doc == null) {
                throw new AutenticacionException("DOCUMENTO_NO_ENCONTRADO", "El documento no existe");
            }
            if (doc.contenido == null || !VerificadorFirmas.sha256Hex(doc.contenido).equals(doc.sha256)) {
                registrarEvento("DOCUMENTO_ALTERADO", s.getIdUsuario(),
                        "Documento " + idDocumento + " de la orden " + doc.idOrden);
                throw new AutenticacionException("DOCUMENTO_ALTERADO", "El documento fue modificado");
            }
            JsonObject r = new JsonObject();
            r.addProperty("idDocumento", idDocumento);
            r.addProperty("tipo", doc.tipo);
            r.addProperty("contenido", Base64.getEncoder().encodeToString(doc.contenido));
            return r;
        } catch (SQLException | GeneralSecurityException e) {
            throw interno(e);
        }
    }

    private static int leerEntero(JsonObject d, String campo) throws AutenticacionException {
        try {
            return CamposJson.entero(d, campo);
        } catch (DatoInvalidoException e) {
            throw new AutenticacionException("DATOS_INVALIDOS", e.getMessage());
        }
    }

    private static JsonObject respuestaId(int idOrden) {
        JsonObject r = new JsonObject();
        r.addProperty("idOrden", idOrden);
        return r;
    }

    private void registrarEvento(String evento, int idUsuario, String detalle) {
        try {
            bitacora.registrar(evento, idUsuario, detalle);
        } catch (SQLException e) {
            System.err.println("No se pudo escribir en la bitácora: " + e.getMessage());
        }
    }

    private static AutenticacionException interno(Exception e) {
        System.err.println("Error interno en órdenes: " + e);
        return new AutenticacionException("ERROR_INTERNO", "No se pudo completar la operación");
    }
}
