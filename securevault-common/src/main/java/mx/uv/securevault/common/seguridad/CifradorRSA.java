package mx.uv.securevault.common.seguridad;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

public final class CifradorRSA {

    public static final String ALGORITMO = "RSA";
    public static final int TAM_LLAVE_BITS = 2048;
    public static final String TRANSFORMACION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";
    private static final OAEPParameterSpec OAEP = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    private CifradorRSA() {
    }

    public static KeyPair generarParLlaves() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance(ALGORITMO);
            kpg.initialize(TAM_LLAVE_BITS);
            return kpg.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new CriptoException("No se pudo generar el par de llaves RSA", e);
        }
    }

    public static byte[] cifrar(byte[] datos, PublicKey publica) {
        try {
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.ENCRYPT_MODE, publica, OAEP);
            return c.doFinal(datos);
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al cifrar con RSA", e);
        }
    }

    public static byte[] descifrar(byte[] cifrado, PrivateKey privada) {
        try {
            Cipher c = Cipher.getInstance(TRANSFORMACION);
            c.init(Cipher.DECRYPT_MODE, privada, OAEP);
            return c.doFinal(cifrado);
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Error al descifrar con RSA", e);
        }
    }

    public static String publicaABase64(PublicKey publica) {
        return Codificacion.aBase64(publica.getEncoded());
    }

    public static PublicKey publicaDesdeBase64(String base64) {
        try {
            return KeyFactory.getInstance(ALGORITMO)
                    .generatePublic(new X509EncodedKeySpec(Codificacion.desdeBase64(base64)));
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Llave pública RSA inválida", e);
        }
    }

    public static PrivateKey privadaDesdeBytes(byte[] pkcs8) {
        try {
            return KeyFactory.getInstance(ALGORITMO).generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } catch (GeneralSecurityException e) {
            throw new CriptoException("Llave privada RSA inválida", e);
        }
    }

    public static void guardarPublicaPEM(PublicKey publica, Path archivo) throws IOException {
        String b64 = java.util.Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(publica.getEncoded());
        String pem = "-----BEGIN PUBLIC KEY-----\n" + b64 + "\n-----END PUBLIC KEY-----\n";
        Files.write(archivo, pem.getBytes(StandardCharsets.US_ASCII));
    }

    public static PublicKey cargarPublicaPEM(Path archivo) throws IOException {
        String pem = new String(Files.readAllBytes(archivo), StandardCharsets.US_ASCII);
        return publicaDesdeBase64(pem.replaceAll("-----(BEGIN|END) PUBLIC KEY-----", "").replaceAll("\\s", ""));
    }
}
