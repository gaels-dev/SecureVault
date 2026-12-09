package mx.uv.securevault.core.herramientas;

import java.io.Console;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;

public final class GeneradorUsuariosIniciales {
    public static final int ITERACIONES = 600_000;
    private static final int LONGITUD_HASH_BITS = 256;
    private static final int LONGITUD_SAL = 16;

    private static final String[][] USUARIOS = {
        {"operador1", "1"}, {"operador2", "1"}, {"operador3", "1"}, {"operador4", "1"},
        {"supervisor1", "2"}, {"supervisor2", "2"}, {"supervisor3", "2"},
        {"oficial1", "3"}, {"oficial2", "3"}
    };

    private final Console consola;
    private final Properties propiedades = new Properties();
    private final StringBuilder inserts = new StringBuilder();
    private final KeyPairGenerator generadorRsa;

    private GeneradorUsuariosIniciales(Console consola) throws GeneralSecurityException {
        this.consola = consola;
        generadorRsa = KeyPairGenerator.getInstance("RSA");
        generadorRsa.initialize(2048, new SecureRandom());
    }

    public static void main(String[] args) {
        try {
            Console consola = System.console();
            if (consola == null) {
                throw new IllegalArgumentException("Ejecuta el generador desde una terminal interactiva.");
            }
            if (args.length > 1) {
                throw new IllegalArgumentException("Uso: GeneradorUsuariosIniciales [directorio-nuevo-de-salida]");
            }
            Path salida = Paths.get("local", "usuarios-generados");
            if (args.length == 1) {
                salida = Paths.get(args[0]);
            }
            salida = salida.toAbsolutePath().normalize();
            if (Files.exists(salida)) {
                throw new IllegalArgumentException("La carpeta de salida ya existe. Elige otra carpeta.");
            }

            GeneradorUsuariosIniciales generador = new GeneradorUsuariosIniciales(consola);
            generador.generar();
            generador.guardar(salida);
            System.out.println("Archivos generados en " + salida);
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (GeneralSecurityException | IOException ex) {
            System.err.println("No se pudo completar la generación de usuarios y llaves.");
            System.exit(1);
        }
    }

    private void generar() throws GeneralSecurityException {
        for (String[] usuario : USUARIOS) {
            generarUsuario(usuario);
        }
    }

    private void generarUsuario(String[] usuario) throws GeneralSecurityException {
        char[] contrasenia = solicitarContrasenia("Contraseña de acceso", usuario[0]);
        byte[] sal = new byte[LONGITUD_SAL];
        byte[] hash = null;
        byte[] privada = null;
        char[] proteccion = null;
        try {
            new SecureRandom().nextBytes(sal);
            hash = pbkdf2(contrasenia, sal);
            Arrays.fill(contrasenia, '\0');
            proteccion = solicitarContrasenia("Contraseña para proteger la llave privada", usuario[0]);
            KeyPair par = generadorRsa.generateKeyPair();
            privada = par.getPrivate().getEncoded();
            String cifrada = ProtectorLlavePrivada.cifrar(privada, proteccion, usuario[0]);
            propiedades.setProperty("usuario." + usuario[0] + ".rsa.privada.cifrada", cifrada);
            agregarInsert(usuario, hash, sal, par);
        } finally {
            Arrays.fill(contrasenia, '\0');
            if (proteccion != null) {
                Arrays.fill(proteccion, '\0');
            }
            if (privada != null) {
                Arrays.fill(privada, (byte) 0);
            }
            if (hash != null) {
                Arrays.fill(hash, (byte) 0);
            }
        }
    }

    private char[] solicitarContrasenia(String etiqueta, String usuario) {
        while (true) {
            char[] contrasenia = consola.readPassword("%s para %s: ", etiqueta, usuario);
            if (contrasenia == null) {
                throw new IllegalArgumentException("Generación cancelada.");
            }
            char[] confirmacion = consola.readPassword("Confirmar: ");
            boolean coincide = contrasenia.length > 0 && Arrays.equals(contrasenia, confirmacion);
            if (confirmacion != null) {
                Arrays.fill(confirmacion, '\0');
            }
            if (coincide) {
                return contrasenia;
            }
            Arrays.fill(contrasenia, '\0');
            if (confirmacion == null) {
                throw new IllegalArgumentException("Generación cancelada.");
            }
            consola.printf("Las contraseñas deben coincidir y contener al menos un carácter.%n");
        }
    }

    private void agregarInsert(String[] usuario, byte[] hash, byte[] sal, KeyPair par) {
        Base64.Encoder base64 = Base64.getEncoder();
        inserts.append(String.format(
                "INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) "
                + "VALUES ('%s', %s, '%s', '%s', '%s');%n",
                usuario[0], usuario[1], base64.encodeToString(hash), base64.encodeToString(sal),
                base64.encodeToString(par.getPublic().getEncoded())));
    }

    private void guardar(Path salida) throws IOException {
        Path padre = salida.getParent();
        Files.createDirectories(padre);
        Path temporal = Files.createTempDirectory(padre, ".usuarios-");
        Path sql = temporal.resolve("usuarios.sql");
        Path configuracion = temporal.resolve("cliente.properties");
        try {
            Files.write(sql, inserts.toString().getBytes(StandardCharsets.UTF_8));
            try (OutputStream archivo = Files.newOutputStream(configuracion)) {
                propiedades.store(archivo, "Llaves privadas cifradas de SecureVault");
            }
            Files.move(temporal, salida);
        } finally {
            Files.deleteIfExists(sql);
            Files.deleteIfExists(configuracion);
            Files.deleteIfExists(temporal);
        }
    }

    public static byte[] pbkdf2(char[] contrasenia, byte[] sal) throws GeneralSecurityException {
        PBEKeySpec especificacion = new PBEKeySpec(contrasenia, sal, ITERACIONES, LONGITUD_HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(especificacion).getEncoded();
        } finally {
            especificacion.clearPassword();
        }
    }
}
