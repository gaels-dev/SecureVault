package mx.uv.securevault.core;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.config.Configuracion;

public final class SecurevaultCore {
    private final AutenticacionProxy autenticacion;

    private SecurevaultCore(AutenticacionProxy autenticacion) {
        this.autenticacion = autenticacion;
    }

    public static void main(String[] args) {
        try {
            if (args.length > 1) {
                throw new IllegalArgumentException("Uso: SecurevaultCore [ruta-a-servidor.properties]");
            }
            AutenticacionProxy autenticacion = AutenticacionProxy.desdeEntorno();
            if (args.length == 1) {
                verificarBaseDeDatos(args[0]);
            }
            new SecurevaultCore(autenticacion).escuchar();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (SQLException ex) {
            System.err.println("No se pudo consultar la tabla roles en MySQL");
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo leer la configuración o iniciar el servidor de Core");
            System.exit(1);
        }
    }

    private static void verificarBaseDeDatos(String ruta) throws IOException, SQLException {
        ConexionBD bd = new ConexionBD(new Configuracion(ruta));
        try (Connection conexion = bd.abrir();
             PreparedStatement consulta = conexion.prepareStatement("SELECT COUNT(*) FROM roles");
             ResultSet resultado = consulta.executeQuery()) {
            resultado.next();
            System.out.println("Conexión a BD correcta. Roles: " + resultado.getInt(1));
        }
    }

    private void escuchar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(ConexionLocal.PUERTO_CORE)) {
            System.out.println("Core escuchando en el puerto local " + ConexionLocal.PUERTO_CORE);
            while (true) {
                Socket aceptado = servidor.accept();
                try (Socket proxy = aceptado) {
                    atender(proxy);
                } catch (IOException ex) {
                    System.err.println("Core cerró una conexión que no pudo procesar");
                }
            }
        }
    }

    private void atender(Socket proxy) throws IOException {
        proxy.setSoTimeout(1500);
        byte[] reenvio = ConexionLocal.TRAMA_PROXY.leer(proxy.getInputStream());
        MensajeRed peticion = JsonRed.leerPing(autenticacion.verificar(reenvio));

        JsonObject datos = new JsonObject();
        datos.addProperty("mensaje", "Servidor disponible");
        byte[] respuesta = JsonRed.escribir(RespuestaRed.exito(peticion, datos));
        ConexionLocal.TRAMA_JSON.escribir(proxy.getOutputStream(), respuesta);
    }
}
