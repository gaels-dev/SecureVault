package mx.uv.securevault.core.bitacora;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import mx.uv.securevault.core.bd.ConexionBD;

/**
 *
 * @author leslie
 */
public final class Bitacora {

    public static final String HASH_INICIAL = 
            "0000000000000000000000000000000000000000000000000000000000000000";
    private static final DateTimeFormatter FORMATO = 
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    
    private final ConexionBD bd;
    
    public Bitacora(ConexionBD bd){
        this.bd = bd;
    }
    
    public synchronized void registrar(String evento, Integer idUsuario, 
            String detalle) throws SQLException{
        LocalDateTime fecha = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        try (Connection conexion = bd.abrir()){
            String anterior = ultimoHash(conexion);
            String actual = calcularHash(fecha, evento, idUsuario, detalle, anterior);
            
            String sql = "INSERT INTO bitacora_seguridad"
                    + "(fecha_hora, evento, id_usuario, detalle, hash_anterior, hash_actual)"
                    + "VALUES (?, ?, ?, ?, ?, ?)";
            
            try(PreparedStatement insertar = conexion.prepareStatement(sql)){
                insertar.setTimestamp(1, Timestamp.valueOf(fecha));
                insertar.setString(2, evento);
                if (idUsuario == null) {
                    insertar.setNull(3, Types.INTEGER);
                } else {
                    insertar.setInt(3, idUsuario);
                }
                insertar.setString(4, detalle);
                insertar.setString(5, anterior);
                insertar.setString(6, actual);
                insertar.executeUpdate();
            }
        }
    }
    
    private String ultimoHash(Connection conexion) throws SQLException {
        String sql = "SELECT hash_actual FROM bitacora_seguridad "
                + "ORDER BY id_registro DESC LIMIT 1";
        try (PreparedStatement consulta = conexion.prepareStatement(sql);
             ResultSet resultado = consulta.executeQuery()) {
            return resultado.next() ? resultado.getString(1) : HASH_INICIAL;
        }
    }
    
    public static String calcularHash(LocalDateTime fecha, String evento, Integer idUsuario,
            String detalle, String hashAnterior) {
            String datos = FORMATO.format(fecha) + "|" + evento + "|"
                + (idUsuario == null ? "" : idUsuario.toString()) + "|" + detalle + "|" + hashAnterior;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(datos.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}