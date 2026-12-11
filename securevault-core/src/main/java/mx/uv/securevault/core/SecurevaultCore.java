package mx.uv.securevault.core;

import java.io.IOException;
import java.util.Base64;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.core.auditoria.ServicioAuditoria;
import mx.uv.securevault.core.autenticacion.GestorCodigosMfa;
import mx.uv.securevault.core.autenticacion.GestorTokens;
import mx.uv.securevault.core.autenticacion.ServicioAutenticacion;
import mx.uv.securevault.core.autenticacion.ServicioCorreo;
import mx.uv.securevault.core.autenticacion.ServicioSesiones;
import mx.uv.securevault.core.bd.ConexionBD;
import mx.uv.securevault.core.bitacora.Bitacora;
import mx.uv.securevault.core.bitacora.ServicioEventos;
import mx.uv.securevault.core.config.Configuracion;
import mx.uv.securevault.core.ordenes.OrdenDAO;
import mx.uv.securevault.core.ordenes.ServicioDecisiones;
import mx.uv.securevault.core.ordenes.ServicioOrdenes;
import mx.uv.securevault.core.seguridad.CifradoBD;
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
            CifradoBD cifrado = new CifradoBD(llaveMaestra());

            GestorTokens tokens = new GestorTokens();
            ServicioCorreo correo = new ServicioCorreo(config);
            ServicioAutenticacion servicio = new ServicioAutenticacion(bd, bitacora, correo, tokens);
            ServicioSesiones sesiones = new ServicioSesiones(tokens, bd, bitacora);
            OrdenDAO ordenDao = new OrdenDAO(bd, cifrado);
            ServicioOrdenes ordenes = new ServicioOrdenes(ordenDao, bitacora);
            ServicioDecisiones decisiones = new ServicioDecisiones(
                    ordenDao, new GestorCodigosMfa(), correo, bitacora);
            ServicioAuditoria auditoria = new ServicioAuditoria(bd, ordenDao, bitacora);
            ServicioEventos eventos = new ServicioEventos(bitacora);

            String host = config.texto("servidor.host", "127.0.0.1");
            int puerto = config.entero("servidor.puerto", ConexionLocal.PUERTO_CORE, 1, 65535);
            int hilos = config.entero("servidor.hilos", 10, 1, 100);
            if (!"127.0.0.1".equals(host) && !"localhost".equals(host)) {
                System.out.println("Aviso: Core escucha fuera de esta computadora; el canal Proxy-Core no usa TLS");
            }

            Despachador despachador = new Despachador(servicio, sesiones, ordenes, decisiones, auditoria, eventos);
            bitacora.registrar("SERVIDOR_INICIADO", null, "Core arrancado en " + host + ":" + puerto);
            new Servidor(autenticacion, bitacora, despachador, host, puerto, hilos).iniciar();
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

    private static byte[] llaveMaestra() {
        String valor = System.getenv("SECUREVAULT_LLAVE_MAESTRA_BASE64");
        if (valor == null || valor.trim().isEmpty()) {
            throw new IllegalStateException("Falta la variable de entorno: SECUREVAULT_LLAVE_MAESTRA_BASE64");
        }
        try {
            return Base64.getDecoder().decode(valor.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("SECUREVAULT_LLAVE_MAESTRA_BASE64 no está en Base64");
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

}
