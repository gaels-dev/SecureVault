package mx.uv.securevault.core.ordenes;

import com.google.gson.JsonObject;
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.GestorCodigosMfa;
import mx.uv.securevault.core.autenticacion.ServicioCorreo;
import mx.uv.securevault.core.autenticacion.Sesion;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.dominio.DatoInvalidoException;

public final class ServicioDecisiones {

    private final OrdenDAO dao;
    private final RevisionOrden revision;
    private final GestorCodigosMfa codigos;
    private final ServicioCorreo correo;
    private final Bitacora bitacora;

    public ServicioDecisiones(OrdenDAO dao, GestorCodigosMfa codigos, ServicioCorreo correo, Bitacora bitacora) {
        this.dao = dao;
        this.revision = new RevisionOrden(dao);
        this.codigos = codigos;
        this.correo = correo;
        this.bitacora = bitacora;
    }

    public JsonObject solicitarMfa(Sesion s, JsonObject d) throws AutenticacionException {
        int idOrden = leerEntero(d, "idOrden");
        String decision = decisionDe(leerTexto(d, "operacion"));
        try {
            buscarPendiente(s, idOrden);
            String destino = dao.correo(s.getIdUsuario());
            GestorCodigosMfa.Emitido emitido = codigos.emitir(s.getIdUsuario(), proposito(decision, idOrden));
            try {
                correo.enviarCodigo(destino, emitido.codigo);
            } catch (AutenticacionException e) {
                codigos.cancelar(s.getIdUsuario());
                registrarEvento("MFA_CORREO_FALLIDO", s.getIdUsuario(), decision + " de la orden " + idOrden);
                throw e;
            }
            registrarEvento("MFA_OPERACION_ENVIADO", s.getIdUsuario(), decision + " de la orden " + idOrden);

            JsonObject r = new JsonObject();
            r.addProperty("tokenMfa", emitido.tokenMfa);
            r.addProperty("correoOculto", ocultar(destino));
            r.addProperty("expiraEnSegundos", GestorCodigosMfa.VIGENCIA_SEGUNDOS);
            return r;
        } catch (SQLException e) {
            throw interno(e);
        }
    }

    public JsonObject resolver(Sesion s, JsonObject d, String decision) throws AutenticacionException {
        int idOrden = leerEntero(d, "idOrden");
        String tokenMfa = leerTexto(d, "tokenMfa");
        String codigo = leerTexto(d, "codigo");
        String fechaHora;
        byte[] firma;
        try {
            fechaHora = NuevaOrden.validarFecha(CamposJson.texto(d, "fechaHora"));
            firma = CamposJson.base64(CamposJson.texto(d, "firma"), "firma");
        } catch (DatoInvalidoException e) {
            throw new AutenticacionException("DATOS_INVALIDOS", e.getMessage());
        }
        try {
            try {
                codigos.verificar(s.getIdUsuario(), tokenMfa, proposito(decision, idOrden), codigo);
            } catch (AutenticacionException e) {
                registrarEvento("MFA_FALLIDO", s.getIdUsuario(),
                        decision + " de la orden " + idOrden + ": " + e.getCodigo());
                throw e;
            }
            OrdenGuardada orden = buscarPendiente(s, idOrden);
            String falla = revision.fallaOperador(orden);
            if (falla != null) {
                registrarEvento("ORDEN_ALTERADA", s.getIdUsuario(), "Orden " + idOrden + ": " + falla);
                throw new AutenticacionException("ORDEN_ALTERADA", falla);
            }
            String cadena = RevisionOrden.cadenaDecision(idOrden, decision, orden.firmaOperador,
                    s.getIdUsuario(), fechaHora);
            if (!revision.firmaValida(s.getIdUsuario(), cadena, firma)) {
                registrarEvento("FIRMA_INVALIDA", s.getIdUsuario(),
                        "Decisión " + decision + " de la orden " + idOrden + " rechazada");
                throw new AutenticacionException("FIRMA_INVALIDA", "La firma no corresponde a la decisión");
            }
            final int idSupervisor = s.getIdUsuario();
            final byte[] firmaDecision = firma;
            final String fechaDecision = fechaHora;
            boolean resuelta = bitacora.conEvento("SOLICITUD_" + decision, idSupervisor,
                    con -> dao.resolver(con, idOrden, decision, idSupervisor, firmaDecision, fechaDecision),
                    ok -> ok ? "Orden " + idOrden : null);
            if (!resuelta) {
                throw yaResuelta();
            }

            JsonObject r = new JsonObject();
            r.addProperty("idOrden", idOrden);
            r.addProperty("estado", decision);
            return r;
        } catch (SQLException | GeneralSecurityException e) {
            throw interno(e);
        }
    }

    private OrdenGuardada buscarPendiente(Sesion s, int idOrden) throws SQLException, AutenticacionException {
        OrdenGuardada orden = dao.cargar(idOrden);
        if (orden == null) {
            throw new AutenticacionException("ORDEN_NO_ENCONTRADA", "La orden no existe");
        }
        if (orden.idOperador == s.getIdUsuario()) {
            registrarEvento("AUTOAPROBACION_BLOQUEADA", s.getIdUsuario(), "Orden " + idOrden);
            throw new AutenticacionException("MISMO_USUARIO", "No puedes resolver una orden propia");
        }
        if (!"PENDIENTE".equals(orden.estado)) {
            throw yaResuelta();
        }
        return orden;
    }

    private static String decisionDe(String operacion) throws AutenticacionException {
        if ("APROBAR".equals(operacion)) {
            return "APROBADA";
        }
        if ("RECHAZAR".equals(operacion)) {
            return "RECHAZADA";
        }
        throw new AutenticacionException("DATOS_INVALIDOS", "Operación no válida");
    }

    private static String proposito(String decision, int idOrden) {
        return decision + ":" + idOrden;
    }

    private static String ocultar(String correo) {
        int arroba = correo.indexOf('@');
        return correo.charAt(0) + "***" + correo.substring(arroba);
    }

    private static int leerEntero(JsonObject d, String campo) throws AutenticacionException {
        try {
            return CamposJson.entero(d, campo);
        } catch (DatoInvalidoException e) {
            throw new AutenticacionException("DATOS_INVALIDOS", e.getMessage());
        }
    }

    private static String leerTexto(JsonObject d, String campo) throws AutenticacionException {
        try {
            return CamposJson.texto(d, campo);
        } catch (DatoInvalidoException e) {
            throw new AutenticacionException("DATOS_INVALIDOS", e.getMessage());
        }
    }

    private static AutenticacionException yaResuelta() {
        return new AutenticacionException("ORDEN_YA_RESUELTA", "La orden ya fue aprobada o rechazada");
    }

    private void registrarEvento(String evento, int idUsuario, String detalle) {
        try {
            bitacora.registrar(evento, idUsuario, detalle);
        } catch (SQLException e) {
            System.err.println("No se pudo escribir en la bitácora: " + e.getMessage());
        }
    }

    private static AutenticacionException interno(Exception e) {
        System.err.println("Error interno en decisiones: " + e);
        return new AutenticacionException("ERROR_INTERNO", "No se pudo completar la operación");
    }
}
