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
import java.util.ArrayList;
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
        public final int idDocumento;
        public final int idOrden;
        public final String tipo;
        public final String sha256;
        public final byte[] contenido;

        DocumentoGuardado(int idDocumento, int idOrden, String tipo, String sha256, byte[] contenido) {
            this.idDocumento = idDocumento;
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

    public JsonArray listar() throws SQLException {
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
                try {
                    o.addProperty("monto", cifrado.descifrarTexto(rs.getBytes("monto_cifrado"), "monto"));
                    o.addProperty("beneficiario",
                            cifrado.descifrarTexto(rs.getBytes("beneficiario_cifrado"), "beneficiario"));
                    o.addProperty("alterada", false);
                } catch (GeneralSecurityException e) {
                    o.addProperty("monto", "ALTERADO");
                    o.addProperty("beneficiario", "ALTERADO");
                    o.addProperty("alterada", true);
                }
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
                PreparedStatement ps = con.prepareStatement("SELECT id_documento, id_orden, tipo, sha256,"
                        + " contenido_cifrado FROM documentos WHERE id_documento = ?")) {
            ps.setInt(1, idDocumento);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? leerDocumento(rs) : null;
            }
        }
    }

    public List<DocumentoGuardado> documentosDe(int idOrden) throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement("SELECT id_documento, id_orden, tipo, sha256,"
                        + " contenido_cifrado FROM documentos WHERE id_orden = ? ORDER BY id_documento")) {
            ps.setInt(1, idOrden);
            try (ResultSet rs = ps.executeQuery()) {
                List<DocumentoGuardado> lista = new ArrayList<>();
                while (rs.next()) {
                    lista.add(leerDocumento(rs));
                }
                return lista;
            }
        }
    }

    private DocumentoGuardado leerDocumento(ResultSet rs) throws SQLException {
        byte[] contenido;
        try {
            contenido = cifrado.descifrar(rs.getBytes("contenido_cifrado"), "documento");
        } catch (GeneralSecurityException e) {
            contenido = null;
        }
        return new DocumentoGuardado(rs.getInt("id_documento"), rs.getInt("id_orden"), rs.getString("tipo"),
                rs.getString("sha256"), contenido);
    }

    public String correo(int idUsuario) throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(
                        "SELECT correo FROM usuarios WHERE id_usuario = ?")) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public List<Integer> idsOrdenes() throws SQLException {
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement("SELECT id_orden FROM ordenes ORDER BY id_orden");
                ResultSet rs = ps.executeQuery()) {
            List<Integer> ids = new ArrayList<>();
            while (rs.next()) {
                ids.add(rs.getInt(1));
            }
            return ids;
        }
    }

    public OrdenGuardada cargar(int idOrden) throws SQLException {
        String sql = "SELECT id_operador, monto_cifrado, beneficiario_cifrado, descripcion_cifrada,"
                + " fecha_hora_solicitud, firma_operador, estado, id_autorizador, firma_autorizador,"
                + " fecha_hora_resolucion FROM ordenes WHERE id_orden = ?";
        try (Connection con = bd.abrir(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, idOrden);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int autorizador = rs.getInt("id_autorizador");
                Integer idAutorizador = rs.wasNull() ? null : autorizador;
                String[] datos = descifrarDatos(rs);
                return new OrdenGuardada(idOrden, rs.getInt("id_operador"), rs.getString("estado"), datos,
                        rs.getString("fecha_hora_solicitud"), rs.getBytes("firma_operador"), idAutorizador,
                        rs.getBytes("firma_autorizador"), rs.getString("fecha_hora_resolucion"));
            }
        }
    }

    private String[] descifrarDatos(ResultSet rs) throws SQLException {
        try {
            return new String[] {
                cifrado.descifrarTexto(rs.getBytes("monto_cifrado"), "monto"),
                cifrado.descifrarTexto(rs.getBytes("beneficiario_cifrado"), "beneficiario"),
                cifrado.descifrarTexto(rs.getBytes("descripcion_cifrada"), "descripcion")
            };
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    public boolean resolver(int idOrden, String estado, int idAutorizador, byte[] firma, String fechaHora)
            throws SQLException {
        String sql = "UPDATE ordenes SET estado = ?, id_autorizador = ?, firma_autorizador = ?,"
                + " fecha_hora_resolucion = ? WHERE id_orden = ? AND estado = 'PENDIENTE'";
        try (Connection con = bd.abrir(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, estado);
            ps.setInt(2, idAutorizador);
            ps.setBytes(3, firma);
            ps.setString(4, fechaHora);
            ps.setInt(5, idOrden);
            return ps.executeUpdate() == 1;
        }
    }
}
