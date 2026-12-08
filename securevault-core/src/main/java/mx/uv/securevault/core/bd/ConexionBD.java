package mx.uv.securevault.core.bd;

import mx.uv.securevault.core.config.Configuracion;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
/**
 *
 * @author lesli
 */
public final class ConexionBD {
    private final String url;
    private final String usuario;
    private final String contrasena;

    public ConexionBD(Configuracion config) {
        this.url = config.texto("bd.url");
        this.usuario = config.texto("bd.usuario");
        this.contrasena = Configuracion.secreto("SECUREVAULT_BD_CONTRASENA");
    }

    public Connection abrir() throws SQLException {
        return DriverManager.getConnection(url, usuario, contrasena);
    }
}
