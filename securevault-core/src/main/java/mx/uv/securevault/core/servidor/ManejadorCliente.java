package mx.uv.securevault.core.servidor;

import java.io.IOException;
import java.net.Socket;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;

final class ManejadorCliente implements Runnable {

    private static final int TIEMPO_ESPERA_MS = 1500;
    private final Socket socket;
    private final AutenticacionProxy autenticacion;
    private final Despachador despachador;

    ManejadorCliente(Socket socket, AutenticacionProxy autenticacion, 
            Despachador despachador) {
        this.socket = socket;
        this.autenticacion = autenticacion;
        this.despachador = despachador;
    }

    @Override
    public void run() {
        try (Socket s = socket) {
            s.setSoTimeout(TIEMPO_ESPERA_MS);
            byte[] trama = ConexionLocal.TRAMA_PROXY.leer(s.getInputStream());
            byte[] json = autenticacion.verificar((trama));
            MensajeRed peticion = JsonRed.leerPing(json);
            
            RespuestaRed respuesta = despachador.atender(peticion);
            ConexionLocal.TRAMA_JSON.escribir(s.getOutputStream(),
                    JsonRed.escribir(respuesta));
            
        } catch (IOException | RuntimeException e) {
            System.err.println("Core cerró una conexión que no pudo procesar");
        }
    }
}