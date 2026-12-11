package mx.uv.securevault.core.autenticacion;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.herramientas.GeneradorUsuariosIniciales;

public final class ServicioAutenticacion {

    private static final int MAX_INTENTOS = 3;
    private static final int MINUTOS_BLOQUEO = 15;
    private static final long VIGENCIA_MFA_MS = 2 * 60 * 1000;
    private static final byte[] SAL_FICTICIA = new byte[16];

    private final ConexionBD bd;
    private final Bitacora bitacora;    
    private final ServicioCorreo correo;
    private final GestorTokens tokens;
    private final SecureRandom aleatorio = new SecureRandom();
    private final Map<Integer, Integer> fallos = new ConcurrentHashMap<>();
    private final Map<String, PendienteMfa> pendientes = new ConcurrentHashMap<>();

    public ServicioAutenticacion(ConexionBD bd, Bitacora bitacora,
            ServicioCorreo correo, GestorTokens tokens) {
        this.bd = bd;
        this.bitacora = bitacora;
        this.correo = correo;
        this.tokens = tokens;
    }

    public JsonObject login(String usuario, String contrasena)
            throws AutenticacionException, SQLException {
        if (usuario.length() > 30 || contrasena.length() > 128) {
            throw credencialesInvalidas();
        }
        char[] clave = contrasena.toCharArray();
        try {
            DatosUsuario datos = buscar(usuario);
            if (datos == null) {
                pbkdf2(clave, SAL_FICTICIA);
                bitacora.registrar("LOGIN_FALLIDO", null, "Usuario inexistente");
                throw credencialesInvalidas();
            }
            if (datos.bloqueado) {
                bitacora.registrar("LOGIN_BLOQUEADO", datos.id, "Intento con cuenta bloqueada");
                throw cuentaBloqueada();
            }
            byte[] calculado = pbkdf2(clave, Base64.getDecoder().decode(datos.sal));
            byte[] guardado = Base64.getDecoder().decode(datos.hash);
            if (!MessageDigest.isEqual(calculado, guardado)) {
                registrarFallo(datos.id);
            }
            fallos.remove(datos.id);
            return iniciarMfa(datos, usuario);
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    public JsonObject verificarMfa(String tokenMfa, String codigo)
            throws AutenticacionException, SQLException {
        PendienteMfa p = pendientes.get(tokenMfa);
        if (p == null || p.expira < System.currentTimeMillis()) {
            if (p != null) {
                pendientes.remove(tokenMfa, p);
            }
            throw codigoExpirado();
        }
        boolean correcto = MessageDigest.isEqual(
                p.codigo.getBytes(StandardCharsets.UTF_8), codigo.getBytes(StandardCharsets.UTF_8));
        if (!correcto) {
            int restantes = p.intentos.decrementAndGet();
            bitacora.registrar("MFA_FALLIDO", p.idUsuario, "Código incorrecto");
            if (restantes <= 0) {
                pendientes.remove(tokenMfa, p);
                throw codigoExpirado();
            }
            throw new AutenticacionException("CODIGO_INVALIDO",
                    "Código incorrecto. Intentos restantes: " + restantes);
        }
        if (!pendientes.remove(tokenMfa, p)) {
            throw codigoExpirado();
        }
        String token = tokens.emitir(p.idUsuario, p.usuario, p.rol);
        bitacora.registrar("LOGIN_EXITOSO", p.idUsuario, "Sesión iniciada");

        JsonObject respuesta = new JsonObject();
        respuesta.addProperty("idUsuario", p.idUsuario);
        respuesta.addProperty("token", token);
        respuesta.addProperty("usuario", p.usuario);
        respuesta.addProperty("rol", p.rol);
        respuesta.addProperty("expiraEnSegundos", GestorTokens.VIGENCIA_SEGUNDOS);
        return respuesta;
    }

    private void registrarFallo(int idUsuario) throws SQLException, AutenticacionException {
        int total = fallos.merge(idUsuario, 1, Integer::sum);
        bitacora.registrar("LOGIN_FALLIDO", idUsuario, "Contraseña incorrecta (" + total + "/3)");
        if (total >= MAX_INTENTOS) {
            fallos.remove(idUsuario);
            try (Connection c = bd.abrir(); PreparedStatement ps = c.prepareStatement(
                    "UPDATE usuarios SET fecha_bloqueo = NOW() WHERE id_usuario = ?")) {
                ps.setInt(1, idUsuario);
                ps.executeUpdate();
            }
            bitacora.registrar("CUENTA_BLOQUEADA", idUsuario,
                    "Bloqueo por " + MINUTOS_BLOQUEO + " minutos");
            throw cuentaBloqueada();
        }
        throw credencialesInvalidas();
    }

    private JsonObject iniciarMfa(DatosUsuario datos, String usuario) throws SQLException, AutenticacionException {
        long ahora = System.currentTimeMillis();
        pendientes.values().removeIf(p -> p.expira < ahora);

        String codigo = String.format("%06d", aleatorio.nextInt(1_000_000));
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String tokenMfa = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        pendientes.put(tokenMfa, new PendienteMfa(datos.id, usuario, datos.rol, codigo,
                ahora + VIGENCIA_MFA_MS));
        try {
            correo.enviarCodigo(datos.correo, codigo);
        } catch (AutenticacionException e) {
            pendientes.remove(tokenMfa);
            bitacora.registrar("MFA_CORREO_FALLIDO", datos.id, "No se pudo enviar el código de inicio de sesión");
            throw e;
        }
        bitacora.registrar("MFA_ENVIADO", datos.id, "Código enviado por correo");

        JsonObject respuesta = new JsonObject();
        respuesta.addProperty("tokenMfa", tokenMfa);
        respuesta.addProperty("correoOculto", ocultar(datos.correo));
        respuesta.addProperty("expiraEnSegundos", VIGENCIA_MFA_MS / 1000);
        return respuesta;
    }

    private DatosUsuario buscar(String usuario) throws SQLException {
        String sql = "SELECT u.id_usuario, u.correo, u.hash_contrasena, u.sal, r.nombre, "
                + "(u.fecha_bloqueo IS NOT NULL AND u.fecha_bloqueo > NOW() - INTERVAL "
                + MINUTOS_BLOQUEO + " MINUTE) AS bloqueado "
                + "FROM usuarios u JOIN roles r ON u.id_rol = r.id_rol WHERE u.nombre_usuario = ?";
        try (Connection c = bd.abrir(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new DatosUsuario(rs.getInt(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getBoolean(6));
            }
        }
    }

    private static byte[] pbkdf2(char[] clave, byte[] sal) {
        try {
            return GeneradorUsuariosIniciales.pbkdf2(clave, sal);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 no disponible", e);
        }
    }

    private static String ocultar(String correo) {
        int arroba = correo.indexOf('@');
        return correo.charAt(0) + "***" + correo.substring(arroba);
    }

    private static AutenticacionException credencialesInvalidas() {
        return new AutenticacionException("CREDENCIALES_INVALIDAS", "Usuario o contraseña incorrectos");
    }

    private static AutenticacionException cuentaBloqueada() {
        return new AutenticacionException("CUENTA_BLOQUEADA",
                "Cuenta bloqueada temporalmente. Intenta en " + MINUTOS_BLOQUEO + " minutos");
    }

    private static AutenticacionException codigoExpirado() {
        return new AutenticacionException("CODIGO_EXPIRADO",
                "El código expiró. Inicia sesión nuevamente");
    }

    private static final class DatosUsuario {

        final int id;
        final String correo, hash, sal, rol;
        final boolean bloqueado;

        DatosUsuario(int id, String correo, String hash, String sal, String rol, boolean bloqueado) {
            this.id = id;
            this.correo = correo;
            this.hash = hash;
            this.sal = sal;
            this.rol = rol;
            this.bloqueado = bloqueado;
        }
    }

    private static final class PendienteMfa {

        final int idUsuario;
        final String usuario, rol, codigo;
        final long expira;
        final AtomicInteger intentos = new AtomicInteger(MAX_INTENTOS);

        PendienteMfa(int idUsuario, String usuario, String rol, String codigo, long expira) {
            this.idUsuario = idUsuario;
            this.usuario = usuario;
            this.rol = rol;
            this.codigo = codigo;
            this.expira = expira;
        }
    }
}
