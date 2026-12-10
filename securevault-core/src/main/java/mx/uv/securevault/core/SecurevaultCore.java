package mx.uv.securevault.core;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.core.autenticacion.GestorTokens;
import mx.uv.securevault.core.autenticacion.ServicioAutenticacion;
import mx.uv.securevault.core.autenticacion.ServicioCorreo;
import mx.uv.securevault.core.autenticacion.ServicioSesiones;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.config.Configuracion;
import mx.uv.securevault.core.servidor.Despachador;
import mx.uv.securevault.core.servidor.Servidor;

public final class SecurevaultCore {

    public static void main(String[] args) {
        try {
            if (args.length != 1) {
                throw new IllegalArgumentException("Uso: SecurevaultCore ruta-a-servidor.properties");
            }
            AutenticacionProxy autenticacion = AutenticacionProxy.desdeEntorno();
            verificarBaseDeDatos(args[0]);

            Configuracion config = new Configuracion(args[0]);
            ConexionBD bd = new ConexionBD(config);
            Bitacora bitacora = new Bitacora(bd);

            GestorTokens tokens = new GestorTokens();
            ServicioAutenticacion servicio = new ServicioAutenticacion(
                    bd, bitacora, new ServicioCorreo(config), tokens);
            ServicioSesiones sesiones = new ServicioSesiones(tokens, bd, bitacora);
            Despachador despachador = new Despachador(servicio, sesiones);

            bitacora.registrar("SERVIDOR_INICIADO", null, "Core arrancado");
            new Servidor(autenticacion, bitacora, despachador, 10).iniciar();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (SQLException ex) {
            System.err.println("No se pudo conectar o escribir en MySQL");
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo leer la configuración o iniciar el servidor de Core");
            System.exit(1);
        }
    }

    private static void verificarBaseDeDatos(String ruta) throws IOException, SQLException {
        ConexionBD bd = new ConexionBD(new Configuracion(ruta));
        try (Connection conexion = bd.abrir(); PreparedStatement consulta = conexion.prepareStatement("SELECT COUNT(*) FROM roles"); ResultSet resultado = consulta.executeQuery()) {
            resultado.next();
            System.out.println("Conexión a BD correcta. Roles: " + resultado.getInt(1));
        }
    }
}
