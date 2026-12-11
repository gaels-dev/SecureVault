package mx.uv.securevault.core.ordenes;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import mx.uv.securevault.core.seguridad.VerificadorFirmas;

public final class RevisionOrden {

    private final OrdenDAO dao;

    public RevisionOrden(OrdenDAO dao) {
        this.dao = dao;
    }

    public String fallaOperador(OrdenGuardada o) throws SQLException, GeneralSecurityException {
        if (!o.datosLegibles) {
            return "Datos cifrados de la orden alterados";
        }
        List<String> hashes = new ArrayList<>();
        for (OrdenDAO.DocumentoGuardado doc : dao.documentosDe(o.idOrden)) {
            if (doc.contenido == null) {
                return "Documento " + doc.idDocumento + " alterado";
            }
            String hash = VerificadorFirmas.sha256Hex(doc.contenido);
            if (!hash.equals(doc.sha256)) {
                return "Hash guardado del documento " + doc.idDocumento + " alterado";
            }
            hashes.add(hash);
        }
        String cadena = NuevaOrden.cadena(o.idOperador, o.monto, o.beneficiario, o.descripcion, o.fechaHora, hashes);
        if (!firmaValida(o.idOperador, cadena, o.firmaOperador)) {
            return "La firma del operador no corresponde a los datos de la orden";
        }
        return null;
    }

    public String fallaDecision(OrdenGuardada o) throws SQLException, GeneralSecurityException {
        if ("PENDIENTE".equals(o.estado)) {
            if (o.idAutorizador != null || o.firmaAutorizador != null) {
                return "Orden pendiente con datos de resolución";
            }
            return null;
        }
        if (o.idAutorizador == null || o.firmaAutorizador == null || o.fechaHoraResolucion == null) {
            return "Orden " + o.estado + " sin firma del autorizador";
        }
        if (o.idAutorizador == o.idOperador) {
            return "El autorizador es el mismo operador";
        }
        String cadena = cadenaDecision(o.idOrden, o.estado, o.firmaOperador, o.idAutorizador,
                o.fechaHoraResolucion);
        if (!firmaValida(o.idAutorizador, cadena, o.firmaAutorizador)) {
            return "La firma del autorizador no corresponde a la decisión";
        }
        return null;
    }

    public static String cadenaDecision(int idOrden, String decision, byte[] firmaOperador, int idSupervisor,
            String fechaHora) throws GeneralSecurityException {
        return idOrden + "|" + decision + "|" + VerificadorFirmas.sha256Hex(firmaOperador) + "|"
                + idSupervisor + "|" + fechaHora;
    }

    boolean firmaValida(int idUsuario, String cadena, byte[] firma) throws SQLException {
        try {
            return VerificadorFirmas.firmaValida(
                    VerificadorFirmas.llavePublica(dao.llavePublica(idUsuario)), cadena, firma);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }
}
