package mx.uv.securevault.common.seguridad;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

public final class ProtectorLlavePrivada {
    private static final int ITERACIONES = 600_000;
    private static final int SAL_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int MAX_BYTES = 8192;

    private ProtectorLlavePrivada() {
    }

    public static String cifrar(byte[] llave, char[] contrasenia, String usuario)
            throws GeneralSecurityException {
        if (llave == null || llave.length == 0 || llave.length > MAX_BYTES) {
            throw new GeneralSecurityException("Formato de llave inválido");
        }
        byte[] sal = new byte[SAL_BYTES];
        byte[] iv = new byte[IV_BYTES];
        SecureRandom random = new SecureRandom();
        random.nextBytes(sal);
        random.nextBytes(iv);
        byte[] clave = derivar(contrasenia, sal);
        try {
            Cipher cifrador = preparar(Cipher.ENCRYPT_MODE, clave, iv);
            cifrador.updateAAD(contexto(usuario));
            byte[] cifrado = cifrador.doFinal(llave);
            ByteBuffer sobre = ByteBuffer.allocate(1 + SAL_BYTES + IV_BYTES + cifrado.length);
            sobre.put((byte) 1).put(sal).put(iv).put(cifrado);
            return Base64.getEncoder().encodeToString(sobre.array());
        } finally {
            Arrays.fill(clave, (byte) 0);
        }
    }

    public static byte[] descifrar(String sobreBase64, char[] contrasenia, String usuario)
            throws GeneralSecurityException {
        byte[] sobre;
        try {
            if (sobreBase64 == null || sobreBase64.length() > 12000) {
                throw new IllegalArgumentException();
            }
            sobre = Base64.getDecoder().decode(sobreBase64);
        } catch (IllegalArgumentException ex) {
            throw new GeneralSecurityException("Formato de llave cifrada inválido");
        }
        if (sobre.length < 1 + SAL_BYTES + IV_BYTES + 17 || sobre[0] != 1) {
            throw new GeneralSecurityException("Formato o versión de llave cifrada inválido");
        }
        ByteBuffer entrada = ByteBuffer.wrap(sobre);
        entrada.get();
        byte[] sal = new byte[SAL_BYTES];
        byte[] iv = new byte[IV_BYTES];
        entrada.get(sal).get(iv);
        byte[] cifrado = new byte[entrada.remaining()];
        entrada.get(cifrado);
        byte[] clave = derivar(contrasenia, sal);
        try {
            Cipher cifrador = preparar(Cipher.DECRYPT_MODE, clave, iv);
            cifrador.updateAAD(contexto(usuario));
            return cifrador.doFinal(cifrado);
        } finally {
            Arrays.fill(clave, (byte) 0);
        }
    }

    private static byte[] derivar(char[] contrasenia, byte[] sal) throws GeneralSecurityException {
        if (contrasenia == null || contrasenia.length == 0) {
            throw new GeneralSecurityException("La contraseña de protección es obligatoria");
        }
        PBEKeySpec especificacion = new PBEKeySpec(contrasenia, sal, ITERACIONES, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(especificacion).getEncoded();
        } finally {
            especificacion.clearPassword();
        }
    }

    private static Cipher preparar(int modo, byte[] clave, byte[] iv) throws GeneralSecurityException {
        Cipher cifrador = Cipher.getInstance("AES/GCM/NoPadding");
        cifrador.init(modo, new SecretKeySpec(clave, "AES"), new GCMParameterSpec(128, iv));
        return cifrador;
    }

    private static byte[] contexto(String usuario) throws GeneralSecurityException {
        if (usuario == null || !usuario.matches("[a-zA-Z0-9_]{1,30}")) {
            throw new GeneralSecurityException("Usuario de la llave inválido");
        }
        return ("SecureVault llave privada v1:" + usuario).getBytes(StandardCharsets.UTF_8);
    }
}
