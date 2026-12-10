package mx.uv.securevault.core.servidor;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.core.bitacora.Bitacora;

final class ManejadorCliente implements Runnable {

    private static final int TIEMPO_ESPERA_MS = 1500;
    private final Socket socket;
    private final AutenticacionProxy autenticacion;
    private final Despachador despachador;
    private final Bitacora bitacora;

    ManejadorCliente(Socket socket, AutenticacionProxy autenticacion, 
            Despachador despachador, Bitacora bitacora) {
        this.socket = socket;
        this.autenticacion = autenticacion;
        this.despachador = despachador;
        this.bitacora = bitacora;
    }

    @Override
    public void run() {
        String origen = socket.getInetAddress().getHostAddress();
        try (Socket s = socket) {
            s.setSoTimeout(TIEMPO_ESPERA_MS);
            byte[] trama = ConexionLocal.TRAMA_PROXY.leer(s.getInputStream());
            byte[] json = autenticacion.verificar(trama);
            MensajeRed peticion = JsonRed.leerPing(json);
            
            RespuestaRed respuesta = despachador.atender(peticion);
            ConexionLocal.TRAMA_JSON.escribir(s.getOutputStream(),
                    JsonRed.escribir(respuesta));
            
        } catch (SocketTimeoutException e){
           registrarRechazo("TIEMPO_AGOTADO", "Conexión sin datos desde: " + origen);
        } catch (IOException | RuntimeException e) {
            registrarRechazo("PETICION_RECHAZADA", "Trama inválida o no autenticada"
                    + "desde " + origen);
        }
    }
    
    private void registrarRechazo(String evento, String detalle) {
        try {
            bitacora.registrar(evento, null, detalle);
        } catch (SQLException e) {
            System.err.println("No se pudo registrar en bitacora: " + evento);
        }
    }
}