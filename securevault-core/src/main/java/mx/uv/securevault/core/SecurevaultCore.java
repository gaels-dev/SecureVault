package mx.uv.securevault.core;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;

public final class SecurevaultCore {
    private final AutenticacionProxy autenticacion;

    private SecurevaultCore(AutenticacionProxy autenticacion) {
        this.autenticacion = autenticacion;
    }

    public static void main(String[] args) {
        try {
            new SecurevaultCore(AutenticacionProxy.desdeEntorno()).escuchar();
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo abrir o mantener el puerto local de Core (5051)");
            System.exit(1);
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
