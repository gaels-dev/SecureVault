package mx.uv.securevault.cliente;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Properties;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;

final class GestorLlavesCliente {
    private final Path archivo;

    GestorLlavesCliente(Path archivo) {
        this.archivo = archivo;
    }

    static GestorLlavesCliente local() throws IOException {
        Path ruta = Paths.get("local", "usuarios-generados", "cliente.properties");
        if (!Files.isRegularFile(ruta)) {
            ruta = Paths.get("..").resolve(ruta);
        }
        if (!Files.isRegularFile(ruta)) {
            throw new IOException("No se encontró local/usuarios-generados/cliente.properties.");
        }
        return new GestorLlavesCliente(ruta);
    }

    byte[] firmar(String usuario, char[] contrasenia, byte[] datos)
            throws IOException, GeneralSecurityException {
        byte[] privada = null;
        try {
            Properties propiedades = new Properties();
            try (InputStream entrada = Files.newInputStream(archivo)) {
                propiedades.load(entrada);
            }
            String cifrada = propiedades.getProperty("usuario." + usuario + ".rsa.privada.cifrada");
            if (cifrada == null) {
                throw new IOException("No hay una llave configurada para el usuario conectado.");
            }
            privada = ProtectorLlavePrivada.descifrar(cifrada, contrasenia, usuario);
            PKCS8EncodedKeySpec especificacion = new PKCS8EncodedKeySpec(privada);
            PrivateKey llave = KeyFactory.getInstance("RSA").generatePrivate(especificacion);
            Signature firma = Signature.getInstance("SHA256withRSA");
            firma.initSign(llave);
            firma.update(datos);
            return firma.sign();
        } finally {
            Arrays.fill(contrasenia, '\0');
            if (privada != null) {
                Arrays.fill(privada, (byte) 0);
            }
        }
    }
}
