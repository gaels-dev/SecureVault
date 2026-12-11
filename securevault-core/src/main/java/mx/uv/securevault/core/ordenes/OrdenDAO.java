package mx.uv.securevault.core.ordenes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.Base64;
import java.util.List;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.dominio.Documento;
import mx.uv.securevault.core.seguridad.CifradoBD;

/**
 *
 * @author leslie
 */
public final class OrdenDAO {

    public static final class DocumentoGuardado {
        public final int idOrden;
        public final String tipo;
        public final String sha256;
        public final byte[] contenido;

        DocumentoGuardado(int idOrden, String tipo, String sha256, byte[] contenido) {
            this.idOrden = idOrden;
            this.tipo = tipo;
            this.sha256 = sha256;
            this.contenido = contenido;
        }
    }

    private final ConexionBD bd;
    private final CifradoBD cifrado;

    public OrdenDAO(ConexionBD bd, CifradoBD cifrado) {
        this.bd = bd;
        this.cifrado = cifrado;
    }

    public Integer buscarPorSolicitud(String idSolicitud) throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(
                        "SELECT id_orden FROM ordenes WHERE id_solicitud = ?")) {
            ps.setString(1, idSolicitud);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    public String llavePublica(int idUsuario) throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(
                        "SELECT llave_publica FROM usuarios WHERE id_usuario = ?")) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public int guardar(int idOperador, String idSolicitud, NuevaOrden o)
            throws SQLException, GeneralSecurityException {
        String sqlOrden = "INSERT INTO ordenes (id_solicitud, id_operador, monto_cifrado, beneficiario_cifrado,"
                + " descripcion_cifrada, fecha_hora_solicitud, firma_operador) VALUES (?, ?, ?, ?, ?, ?, ?)";
        String sqlDoc = "INSERT INTO documentos (id_orden, tipo, tamano_bytes, sha256, contenido_cifrado)"
                + " VALUES (?, ?, ?, ?, ?)";
        try (Connection con = bd.abrir()) {
            con.setAutoCommit(false);
            try {
                int idOrden;
                try (PreparedStatement ps = con.prepareStatement(sqlOrden, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, idSolicitud);
                    ps.setInt(2, idOperador);
                    ps.setBytes(3, cifrado.cifrarTexto(o.getMonto().paraFirma(), "monto"));
                    ps.setBytes(4, cifrado.cifrarTexto(o.getBeneficiario().getValor(), "beneficiario"));
                    ps.setBytes(5, cifrado.cifrarTexto(o.getDescripcion().getValor(), "descripcion"));
                    ps.setString(6, o.getFechaHora());
                    ps.setBytes(7, o.getFirma());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        rs.next();
                        idOrden = rs.getInt(1);
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(sqlDoc)) {
                    List<Documento> docs = o.getDocumentos().getDocumentos();
                    for (int i = 0; i < docs.size(); i++) {
                        ps.setInt(1, idOrden);
                        ps.setString(2, docs.get(i).getTipo());
                        ps.setInt(3, docs.get(i).getTamano());
                        ps.setString(4, o.getHashes().get(i));
                        ps.setBytes(5, cifrado.cifrar(docs.get(i).getContenido(), "documento"));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                con.commit();
                return idOrden;
            } catch (SQLIntegrityConstraintViolationException e) {
                con.rollback();  
                Integer previa = buscarPorSolicitud(idSolicitud);
                if (previa == null) {
                    throw e;
                }
                return previa;
            } catch (SQLException | GeneralSecurityException | RuntimeException e) {
                con.rollback();
                throw e;
            }
        }
    }

    public JsonArray listar() throws SQLException, GeneralSecurityException {
        String sql = "SELECT o.id_orden, u.nombre_usuario, o.monto_cifrado, o.beneficiario_cifrado,"
                + " o.fecha_hora_solicitud, o.estado,"
                + " (SELECT COUNT(*) FROM documentos d WHERE d.id_orden = o.id_orden) AS num_docs"
                + " FROM ordenes o JOIN usuarios u ON u.id_usuario = o.id_operador"
                + " ORDER BY o.id_orden DESC";
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            JsonArray lista = new JsonArray();
            while (rs.next()) {
                JsonObject o = new JsonObject();
                o.addProperty("idOrden", rs.getInt("id_orden"));
                o.addProperty("operador", rs.getString("nombre_usuario"));
                o.addProperty("monto", cifrado.descifrarTexto(rs.getBytes("monto_cifrado"), "monto"));
                o.addProperty("beneficiario",
                        cifrado.descifrarTexto(rs.getBytes("beneficiario_cifrado"), "beneficiario"));
                o.addProperty("fechaHora", rs.getString("fecha_hora_solicitud"));
                o.addProperty("estado", rs.getString("estado"));
                o.addProperty("numDocumentos", rs.getInt("num_docs"));
                lista.add(o);
            }
            return lista;
        }
    }

    public JsonObject detalle(int idOrden) throws SQLException, GeneralSecurityException {
        String sql = "SELECT o.*, u.nombre_usuario FROM ordenes o"
                + " JOIN usuarios u ON u.id_usuario = o.id_operador WHERE o.id_orden = ?";
        try (Connection con = bd.abrir()) {
            JsonObject o = new JsonObject();
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, idOrden);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    o.addProperty("idOrden", idOrden);
                    o.addProperty("idOperador", rs.getInt("id_operador"));
                    o.addProperty("operador", rs.getString("nombre_usuario"));
                    o.addProperty("monto", cifrado.descifrarTexto(rs.getBytes("monto_cifrado"), "monto"));
                    o.addProperty("beneficiario",
                            cifrado.descifrarTexto(rs.getBytes("beneficiario_cifrado"), "beneficiario"));
                    o.addProperty("descripcion",
                            cifrado.descifrarTexto(rs.getBytes("descripcion_cifrada"), "descripcion"));
                    o.addProperty("fechaHora", rs.getString("fecha_hora_solicitud"));
                    o.addProperty("firmaOperador",
                            Base64.getEncoder().encodeToString(rs.getBytes("firma_operador")));
                    o.addProperty("estado", rs.getString("estado"));
                    o.addProperty("fechaHoraResolucion", rs.getString("fecha_hora_resolucion"));
                }
            }
            JsonArray docs = new JsonArray();
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT id_documento, tipo, tamano_bytes, sha256 FROM documentos"
                    + " WHERE id_orden = ? ORDER BY id_documento")) {
                ps.setInt(1, idOrden);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        JsonObject doc = new JsonObject();
                        doc.addProperty("idDocumento", rs.getInt("id_documento"));
                        doc.addProperty("tipo", rs.getString("tipo"));
                        doc.addProperty("tamano", rs.getInt("tamano_bytes"));
                        doc.addProperty("sha256", rs.getString("sha256"));
                        docs.add(doc);
                    }
                }
            }
            o.add("documentos", docs);
            return o;
        }
    }

    public DocumentoGuardado documento(int idDocumento) throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(
                        "SELECT id_orden, tipo, sha256, contenido_cifrado FROM documentos WHERE id_documento = ?")) {
            ps.setInt(1, idDocumento);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                byte[] contenido;
                try {
                    contenido = cifrado.descifrar(rs.getBytes("contenido_cifrado"), "documento");
                } catch (GeneralSecurityException e) {
                    contenido = null; 
                }
                return new DocumentoGuardado(rs.getInt("id_orden"), rs.getString("tipo"),
                        rs.getString("sha256"), contenido);
            }
        }
    }
}
