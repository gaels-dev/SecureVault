package mx.uv.securevault.common.red;

import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.PublicKey;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;

public final class ClienteSeguro {

    public static final int TIEMPO_ESPERA_MS = 15_000;
    public static final String ARCHIVO_PUBLICA = "proxy-publica.pem";

    private final PublicKey publicaProxy;

    public ClienteSeguro(PublicKey publicaProxy) {
        this.publicaProxy = publicaProxy;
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
        CanalSeguro.Sobre sobre = CanalSeguro.cifrarPeticion(JsonRed.escribir(peticion), publicaProxy);
        try (Socket proxy = ConexionLocal.conectar(ConexionLocal.PUERTO_PROXY, TIEMPO_ESPERA_MS)) {
            CanalSeguro.TRAMA.escribir(proxy.getOutputStream(), sobre.getTrama());
            byte[] cifrada = CanalSeguro.TRAMA.leer(proxy.getInputStream());
            return JsonRed.leerRespuesta(CanalSeguro.descifrarRespuesta(cifrada, sobre.getClave()), peticion);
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
