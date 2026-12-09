package mx.uv.securevault.consola;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;

public final class SecurevaultConsola {
    private static final int MAX_CONEXIONES_POR_SEGUNDO = 10;
    private final AutenticacionProxy autenticacion;
    private long inicioVentana = System.nanoTime();
    private int conexionesEnVentana;

    private SecurevaultConsola(AutenticacionProxy autenticacion) {
        this.autenticacion = autenticacion;
    }

    public static void main(String[] args) {
        try {
            new SecurevaultConsola(AutenticacionProxy.desdeEntorno()).escuchar();
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo abrir o mantener el puerto local del proxy (5050)");
            System.exit(1);
        }
    }

    private void escuchar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(ConexionLocal.PUERTO_PROXY)) {
            System.out.println("Proxy escuchando en el puerto local " + ConexionLocal.PUERTO_PROXY);
            while (true) {
                Socket aceptado = servidor.accept();
                try (Socket cliente = aceptado) {
                    if (admitirConexionLocal()) {
                        atender(cliente);
                    }
                } catch (IOException ex) {
                    System.err.println("Proxy cerró una conexión que no pudo procesar");
                }
            }
        }
    }

    // La prueba usa una sola dirección de origen porque el proxy escucha en loopback.
    private boolean admitirConexionLocal() {
        long ahora = System.nanoTime();
        if (ahora - inicioVentana >= TimeUnit.SECONDS.toNanos(1)) {
            inicioVentana = ahora;
            conexionesEnVentana = 0;
        }
        return ++conexionesEnVentana <= MAX_CONEXIONES_POR_SEGUNDO;
    }

    private void atender(Socket cliente) throws IOException {
        cliente.setSoTimeout(1500);
        byte[] contenido = ConexionLocal.TRAMA_JSON.leer(cliente.getInputStream());
        MensajeRed peticion = JsonRed.leerPing(contenido);
        byte[] respuesta;
        try {
            respuesta = reenviar(contenido, peticion);
        } catch (IOException ex) {
            System.err.println("Proxy no recibió una respuesta válida de Core");
            respuesta = JsonRed.escribir(RespuestaRed.error(peticion, "CORE_NO_DISPONIBLE",
                    "El servidor no pudo responder al PING"));
        }
        ConexionLocal.TRAMA_JSON.escribir(cliente.getOutputStream(), respuesta);
    }

    private byte[] reenviar(byte[] contenido, MensajeRed peticion) throws IOException {
        try (Socket servidor = ConexionLocal.conectar(ConexionLocal.PUERTO_CORE, 2000)) {
            ConexionLocal.TRAMA_PROXY.escribir(servidor.getOutputStream(), autenticacion.firmar(contenido));
            byte[] respuesta = ConexionLocal.TRAMA_JSON.leer(servidor.getInputStream());
            JsonRed.leerRespuestaPing(respuesta, peticion);
            return respuesta;
        }
    }
}
