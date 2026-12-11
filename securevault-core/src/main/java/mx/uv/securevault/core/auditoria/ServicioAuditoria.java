package mx.uv.securevault.core.auditoria;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import mx.uv.securevault.core.autenticacion.AutenticacionException;
import mx.uv.securevault.core.autenticacion.Sesion;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.ordenes.OrdenDAO;
import mx.uv.securevault.core.ordenes.OrdenGuardada;
import mx.uv.securevault.core.ordenes.RevisionOrden;

public final class ServicioAuditoria {

    private final ConexionBD bd;
    private final OrdenDAO ordenes;
    private final RevisionOrden revision;
    private final Bitacora bitacora;

    public ServicioAuditoria(ConexionBD bd, OrdenDAO ordenes, Bitacora bitacora) {
        this.bd = bd;
        this.ordenes = ordenes;
        this.revision = new RevisionOrden(ordenes);
        this.bitacora = bitacora;
    }

    public JsonObject consultar() throws AutenticacionException {
        try {
            JsonArray lista = new JsonArray();
            for (Registro r : leerBitacora()) {
                lista.add(r.json());
            }
            JsonObject respuesta = new JsonObject();
            respuesta.add("registros", lista);
            return respuesta;
        } catch (SQLException e) {
            throw interno(e);
        }
    }

    public JsonObject ejecutar(Sesion s) throws AutenticacionException {
        try {
            JsonArray registros = new JsonArray();
            int fallosBitacora = 0;
            String esperado = Bitacora.HASH_INICIAL;
            for (Registro r : leerBitacora()) {
                String motivo = "";
                if (!r.hashAnterior.equals(esperado)) {
                    motivo = "Cadena rota: el hash anterior no coincide con el registro previo";
                } else if (!Bitacora.calcularHash(r.fecha, r.evento, r.idUsuario, r.detalle, r.hashAnterior)
                        .equals(r.hashActual)) {
                    motivo = "Registro modificado: el hash no corresponde a su contenido";
                }
                esperado = r.hashActual;
                if (!motivo.isEmpty()) {
                    fallosBitacora++;
                }
                JsonObject json = r.json();
                json.addProperty("ok", motivo.isEmpty());
                json.addProperty("motivo", motivo);
                registros.add(json);
            }

            JsonArray listaOrdenes = new JsonArray();
            int fallosOrdenes = 0;
            for (int idOrden : ordenes.idsOrdenes()) {
                OrdenGuardada o = ordenes.cargar(idOrden);
                if (o == null) {
                    continue;
                }
                String motivo = revision.fallaOperador(o);
                if (motivo == null) {
                    motivo = revision.fallaDecision(o);
                }
                if (motivo != null) {
                    fallosOrdenes++;
                }
                JsonObject json = new JsonObject();
                json.addProperty("idOrden", idOrden);
                json.addProperty("estado", o.estado);
                json.addProperty("ok", motivo == null);
                json.addProperty("motivo", motivo == null ? "" : motivo);
                listaOrdenes.add(json);
            }

            JsonObject respuesta = new JsonObject();
            respuesta.add("registros", registros);
            respuesta.add("ordenes", listaOrdenes);
            bitacora.registrar("AUDITORIA_EJECUTADA", s.getIdUsuario(),
                    "Bitácora: " + registros.size() + " registros, " + fallosBitacora + " con fallas. Órdenes: "
                    + listaOrdenes.size() + ", " + fallosOrdenes + " con fallas");
            return respuesta;
        } catch (SQLException | GeneralSecurityException e) {
            throw interno(e);
        }
    }

    private List<Registro> leerBitacora() throws SQLException {
        String sql = "SELECT b.id_registro, b.fecha_hora, b.evento, b.id_usuario, u.nombre_usuario, b.detalle,"
                + " b.hash_anterior, b.hash_actual FROM bitacora_seguridad b"
                + " LEFT JOIN usuarios u ON u.id_usuario = b.id_usuario ORDER BY b.id_registro";
        try (Connection con = bd.abrir();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            List<Registro> lista = new ArrayList<>();
            while (rs.next()) {
                int id = rs.getInt("id_usuario");
                Integer idUsuario = rs.wasNull() ? null : id;
                lista.add(new Registro(rs.getLong("id_registro"), rs.getTimestamp("fecha_hora").toLocalDateTime(),
                        rs.getString("evento"), idUsuario, rs.getString("nombre_usuario"), rs.getString("detalle"),
                        rs.getString("hash_anterior"), rs.getString("hash_actual")));
            }
            return lista;
        }
    }

    private static AutenticacionException interno(Exception e) {
        System.err.println("Error interno en auditoría: " + e);
        return new AutenticacionException("ERROR_INTERNO", "No se pudo completar la operación");
    }

    private static final class Registro {
        final long id;
        final LocalDateTime fecha;
        final String evento;
        final Integer idUsuario;
        final String usuario;
        final String detalle;
        final String hashAnterior;
        final String hashActual;

        Registro(long id, LocalDateTime fecha, String evento, Integer idUsuario, String usuario, String detalle,
                String hashAnterior, String hashActual) {
            this.id = id;
            this.fecha = fecha;
            this.evento = evento;
            this.idUsuario = idUsuario;
            this.usuario = usuario;
            this.detalle = detalle;
            this.hashAnterior = hashAnterior;
            this.hashActual = hashActual;
        }

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("id", id);
            o.addProperty("fechaHora", fecha.atZone(ZoneId.systemDefault()).toInstant().toString());
            o.addProperty("evento", evento);
            o.addProperty("usuario", usuario == null ? "" : usuario);
            o.addProperty("detalle", detalle);
            return o;
        }
    }
}
