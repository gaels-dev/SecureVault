package mx.uv.securevault.common.red;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public final class ConexionLocal {
    public static final int PUERTO_PROXY = 5050;
    public static final int PUERTO_CORE = 5051;
    /** Acuerdo P-16: 12 MiB para el JSON (una orden con hasta 5 documentos de 1 MiB en Base64). */
    public static final int MAX_JSON_BYTES = 12 * 1024 * 1024;
    /**
     * Acuerdo P-16: 16 MiB para el sobre del Proxy. El JSON va en Base64 dentro del sobre
     * (12 MiB → 16 MiB exactos), así que se suman 4 KiB para los demás campos del sobre.
     */
    public static final int MAX_SOBRE_PROXY_BYTES = 16 * 1024 * 1024 + 4 * 1024;
    public static final TramaTcp TRAMA_JSON = new TramaTcp(MAX_JSON_BYTES);
    public static final TramaTcp TRAMA_PROXY = new TramaTcp(MAX_SOBRE_PROXY_BYTES);

    private ConexionLocal() {
    }

    public static ServerSocket escuchar(int puerto) throws IOException {
        return new ServerSocket(puerto, 16, InetAddress.getLoopbackAddress());
    }

    /** Abre el puerto en la dirección indicada (127.0.0.1, la IP de LAN o de Tailscale, o 0.0.0.0). */
    public static ServerSocket escuchar(String host, int puerto) throws IOException {
        return new ServerSocket(puerto, 16, InetAddress.getByName(host));
    }

    /** Se conecta a otra computadora; espera hasta 3 s a que acepte la conexión. */
    public static Socket conectar(String host, int puerto, int timeoutLecturaMs) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getByName(host), puerto), 3000);
            socket.setSoTimeout(timeoutLecturaMs);
            return socket;
        } catch (IOException ex) {
            try {
                socket.close();
            } catch (IOException cierre) {
                ex.addSuppressed(cierre);
            }
            throw ex;
        }
    }

    public static Socket conectar(int puerto, int timeoutLecturaMs) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), puerto), 1000);
            socket.setSoTimeout(timeoutLecturaMs);
            return socket;
        } catch (IOException ex) {
            try {
                socket.close();
            } catch (IOException cierre) {
                ex.addSuppressed(cierre);
            }
            throw ex;
        }
    }
}
