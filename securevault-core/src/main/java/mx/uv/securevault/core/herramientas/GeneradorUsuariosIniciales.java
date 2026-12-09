package mx.uv.securevault.core.herramientas;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.Console;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

public final class GeneradorUsuariosIniciales {

    public static final int ITERACIONES = 600_000;
    private static final int LONGITUD_HASH_BITS = 256;
    private static final int LONGITUD_SAL = 16;

    private static final String[][] USUARIOS = {
        {"operador1", "1"}, {"operador2", "1"}, {"operador3", "1"}, {"operador4", "1"},
        {"supervisor1", "2"}, {"supervisor2", "2"}, {"supervisor3", "2"},
        {"oficial1", "3"}, {"oficial2", "3"}
    };

    private GeneradorUsuariosIniciales() { }

    public static void main(String[] args) throws Exception {
        Console consola = System.console();
        if (consola == null) {
            throw new IllegalStateException("Ejecutar desde una terminal");
        }
        SecureRandom random = new SecureRandom();
        KeyPairGenerator generadorRsa = KeyPairGenerator.getInstance("RSA");
        generadorRsa.initialize(2048, random);
        Base64.Encoder b64 = Base64.getEncoder();

        StringBuilder inserts = new StringBuilder();
        StringBuilder properties = new StringBuilder();

        for (String[] u : USUARIOS) {
            char[] contrasena = consola.readPassword("Contraseña para %s: ", u[0]);
            byte[] sal = new byte[LONGITUD_SAL];
            random.nextBytes(sal);
            byte[] hash = pbkdf2(contrasena, sal);
            Arrays.fill(contrasena, '\0');

            KeyPair par = generadorRsa.generateKeyPair();

            inserts.append(String.format(
                "INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) "
                + "VALUES ('%s', %s, '%s', '%s', '%s');%n",
                u[0], u[1], b64.encodeToString(hash), b64.encodeToString(sal),
                b64.encodeToString(par.getPublic().getEncoded())));

            properties.append(String.format("llave.%s=%s%n",
                u[0], b64.encodeToString(par.getPrivate().getEncoded())));

            Arrays.fill(hash, (byte) 0);
        }

        System.out.println("-- INSERTs para bd/");
        System.out.print(inserts);
        System.out.println("\n# Bloque de properties para A (NO subir al repo)");
        System.out.print(properties);
    }

    public static byte[] pbkdf2(char[] contrasena, byte[] sal) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(contrasena, sal, ITERACIONES, LONGITUD_HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}
