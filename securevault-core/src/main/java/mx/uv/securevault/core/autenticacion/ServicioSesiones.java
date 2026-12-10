package mx.uv.securevault.core.autenticacion;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.util.Arrays;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.bitacora.Bitacora;

/**
 *
 * @author leslie
 */
public final class ServicioSesiones {
    private final GestorTokens tokens;
    private final ConexionBD bd;
    private final Bitacora bitacora;

    public ServicioSesiones(GestorTokens tokens, ConexionBD bd, Bitacora bitacora) {
        this.tokens = tokens;
        this.bd = bd;
        this.bitacora = bitacora;
    }

    public Sesion validar(String token) throws AutenticacionException, SQLException {
        Sesion sesion;
        try {
            sesion = tokens.validar(token);
        } catch (AutenticacionException e) {
            bitacora.registrar("TOKEN_RECHAZADO", null, e.getCodigo());
            throw e;
        }
        if (estaRevocado(sesion.getJti())) {
            bitacora.registrar("TOKEN_RECHAZADO", sesion.getIdUsuario(), "TOKEN_REVOCADO");
            throw tokenRevocado();
        }
        return sesion;
    }

    public void exigirRol(Sesion sesion, String... rolesPermitidos)
            throws AutenticacionException, SQLException {
        if (!Arrays.asList(rolesPermitidos).contains(sesion.getRol())) {
            bitacora.registrar("ACCESO_DENEGADO", sesion.getIdUsuario(),
                    "Rol " + sesion.getRol() + " sin permiso");
            throw new AutenticacionException("SIN_PERMISO", "No tienes permiso para esta operación");
        }
    }

    public void cerrar(String token) throws AutenticacionException, SQLException {
        Sesion sesion = validar(token);
        String sql = "INSERT INTO tokens_revocados (jti, fecha_expiracion) VALUES (?, ?)";
        try (Connection c = bd.abrir(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, sesion.getJti());
            ps.setTimestamp(2, new Timestamp(sesion.getExpira() * 1000));
            ps.executeUpdate();
        } catch (SQLIntegrityConstraintViolationException e) {
            throw tokenRevocado();
        }
        bitacora.registrar("LOGOUT", sesion.getIdUsuario(), "Sesión cerrada");
    }

    private boolean estaRevocado(String jti) throws SQLException {
        String sql = "SELECT 1 FROM tokens_revocados WHERE jti = ?";
        try (Connection c = bd.abrir(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, jti);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static AutenticacionException tokenRevocado() {
        return new AutenticacionException("TOKEN_REVOCADO", "La sesión ya fue cerrada");
    }
}
