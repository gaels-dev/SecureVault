package mx.uv.securevault.core;

import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.config.Configuracion;
import mx.uv.securevault.core.servidor.Servidor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 *
 * @author gaels
 */
public class SecurevaultCore {

    public static void main(String[] args) throws Exception {
        Configuracion config = new Configuracion("servidor.properties");
        ConexionBD bd = new ConexionBD(config);

        try (Connection conexion = bd.abrir();
             PreparedStatement consulta = conexion.prepareStatement("SELECT COUNT(*) FROM roles");
             ResultSet resultado = consulta.executeQuery()) {
            resultado.next();
            System.out.println("Conexión a BD correcta. Roles: " + resultado.getInt(1));
        }

        new Servidor(config.entero("servidor.puerto"), config.entero("servidor.hilos")).iniciar();
    }
}
