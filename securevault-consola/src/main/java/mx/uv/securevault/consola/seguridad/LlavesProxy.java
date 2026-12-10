package mx.uv.securevault.consola.seguridad;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;

public final class LlavesProxy {

    public static final String VARIABLE_CONTRASENA = "SECUREVAULT_PROXY_LLAVE_PASS";
    public static final String ARCHIVO_PRIVADA = "proxy-privada.cifrada";
    public static final String ARCHIVO_PUBLICA = "proxy-publica.pem";
    public static final int MIN_CONTRASENA = 12;
    private static final String USUARIO = "proxy";

    private LlavesProxy() {
    }

    public static Path carpetaPorDefecto() {
        Path local = Paths.get("local", "proxy");
        if (Files.isDirectory(Paths.get("..", "securevault-consola"))) {
            return Paths.get("..").resolve(local).normalize();
        }
        return local;
    }

    public static char[] contrasenaDesdeEntorno() {
        String valor = System.getenv(VARIABLE_CONTRASENA);
        if (valor == null) {
            throw new IllegalArgumentException("Configura la variable de entorno " + VARIABLE_CONTRASENA);
        }
        char[] contrasena = valor.toCharArray();
        validarContrasena(contrasena);
        return contrasena;
    }

    public static void validarContrasena(char[] contrasena) {
        if (contrasena == null || contrasena.length < MIN_CONTRASENA) {
            throw new IllegalArgumentException("La contraseña de la llave del proxy debe tener al menos "
                    + MIN_CONTRASENA + " caracteres");
        }
    }

    public static String generar(Path carpeta, char[] contrasena) throws IOException, GeneralSecurityException {
        validarContrasena(contrasena);
        Path privada = carpeta.resolve(ARCHIVO_PRIVADA);
        Path publica = carpeta.resolve(ARCHIVO_PUBLICA);
        if (Files.exists(privada) || Files.exists(publica)) {
            throw new IllegalStateException("Ya existen llaves del proxy en " + carpeta.toAbsolutePath().normalize()
                    + ". Si de verdad quieres generar otras, borra esos archivos primero.");
        }
        Files.createDirectories(carpeta);

        KeyPair par = CifradorRSA.generarParLlaves();
        byte[] pkcs8 = par.getPrivate().getEncoded();
        try {
            String cifrada = ProtectorLlavePrivada.cifrar(pkcs8, contrasena, USUARIO);
            Files.write(privada, cifrada.getBytes(StandardCharsets.US_ASCII), StandardOpenOption.CREATE_NEW);
        } finally {
            Memoria.limpiar(pkcs8);
        }
        CifradorRSA.guardarPublicaPEM(par.getPublic(), publica);
        return huella(par.getPublic());
    }
    
    public static PrivateKey cargarPrivada(Path carpeta, char[] contrasena) throws IOException, GeneralSecurityException {
        String cifrada = new String(Files.readAllBytes(carpeta.resolve(ARCHIVO_PRIVADA)), StandardCharsets.US_ASCII).trim();
        byte[] pkcs8 = ProtectorLlavePrivada.descifrar(cifrada, contrasena, USUARIO);
        try {
            return CifradorRSA.privadaDesdeBytes(pkcs8);
        } finally {
            Memoria.limpiar(pkcs8);
        }
    }

    public static PublicKey cargarPublica(Path carpeta) throws IOException {
        return CifradorRSA.cargarPublicaPEM(carpeta.resolve(ARCHIVO_PUBLICA));
    }

    public static String huella(PublicKey publica) {
        String hex = HashSHA256.calcularHex(publica.getEncoded());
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
