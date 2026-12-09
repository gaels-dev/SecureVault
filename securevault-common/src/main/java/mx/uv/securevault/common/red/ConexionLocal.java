package mx.uv.securevault.common.red;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public final class ConexionLocal {
    public static final int PUERTO_PROXY = 5050;
    public static final int PUERTO_CORE = 5051;
    public static final TramaTcp TRAMA_JSON = new TramaTcp(4096);
    public static final TramaTcp TRAMA_PROXY = new TramaTcp(8192);

    private ConexionLocal() {
    }

    public static ServerSocket escuchar(int puerto) throws IOException {
        return new ServerSocket(puerto, 16, InetAddress.getLoopbackAddress());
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
