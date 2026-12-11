package mx.uv.securevault.common.red;

import java.io.IOException;
import java.net.Socket;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.PublicKey;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;

public final class ClienteSeguro {

    public static final int TIEMPO_ESPERA_MS = 15_000;
    public static final String ARCHIVO_PUBLICA = "proxy-publica.pem";

    private final PublicKey publicaProxy;
    private final int puerto;
    private final String host;

    public ClienteSeguro(PublicKey publicaProxy) {
        this(publicaProxy, ConexionLocal.PUERTO_PROXY);
    }

    public ClienteSeguro(PublicKey publicaProxy, int puerto) {
        this(publicaProxy, "127.0.0.1", puerto);
    }

    public ClienteSeguro(PublicKey publicaProxy, String host, int puerto) {
        if (publicaProxy == null || host == null || host.trim().isEmpty()
                || puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException("Destino del proxy inválido");
        }
        this.publicaProxy = publicaProxy;
        this.puerto = puerto;
        this.host = host.trim();
    }

    public static ClienteSeguro desdeArchivo() throws IOException {
        Path ruta = Paths.get("local", "proxy", ARCHIVO_PUBLICA);
        if (!Files.isRegularFile(ruta)) {
            ruta = Paths.get("..", "local", "proxy", ARCHIVO_PUBLICA);
        }
        if (!Files.isRegularFile(ruta)) {
            throw new IOException("No se encontró la llave pública del proxy (local/proxy/" + ARCHIVO_PUBLICA + ")");
        }
        return new ClienteSeguro(CifradorRSA.cargarPublicaPEM(ruta));
    }

    public RespuestaRed enviar(MensajeRed peticion) throws IOException {
        byte[] json = JsonRed.escribir(peticion);
        RespuestaRed respuesta = enviarBytes(peticion, json);
        return respuesta;
    }

    public RespuestaRed enviar(PeticionConSecretos peticion) throws IOException {
        byte[] json;
        try {
            json = peticion.serializar();
        } finally {
            peticion.close();
        }
        RespuestaRed respuesta = enviarBytes(peticion.getSolicitud(), json);
        return respuesta;
    }

    private RespuestaRed enviarBytes(MensajeRed peticion, byte[] json) throws IOException {
        CanalSeguro.Sobre sobre;
        try {
            sobre = CanalSeguro.cifrarPeticion(json, publicaProxy);
        } finally {
            Memoria.limpiar(json);
        }
        try (Socket proxy = conectar()) {
            CanalSeguro.TRAMA.escribir(proxy.getOutputStream(), sobre.getTrama());
            byte[] cifrada = CanalSeguro.TRAMA.leer(proxy.getInputStream());
            byte[] respuesta = CanalSeguro.descifrarRespuesta(cifrada, sobre.getClave());
            try {
                RespuestaRed recibida = JsonRed.leerRespuesta(respuesta, peticion);
                return recibida;
            } finally {
                Memoria.limpiar(respuesta);
            }
        }
    }

    private Socket conectar() throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, puerto), 3000);
            socket.setSoTimeout(TIEMPO_ESPERA_MS);
            return socket;
        } catch (IOException | RuntimeException ex) {
            try {
                socket.close();
            } catch (IOException cierre) {
                ex.addSuppressed(cierre);
            }
            throw ex;
        }
    }

    public String huella() {
        String hex = HashSHA256.calcularHex(publicaProxy.getEncoded());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 32; i += 2) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(hex, i, i + 2);
        }
        return sb.toString().toUpperCase();
    }
}
