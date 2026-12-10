package mx.uv.securevault.common.red;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class AutenticacionProxy {
    private static final long VENTANA_MS = 30_000;
    private static final String ALGORITMO = "HmacSHA256";
    private static final byte[] CONTEXTO = "SecureVault Proxy v1\0".getBytes(StandardCharsets.US_ASCII);
    private final SecureRandom aleatorio = new SecureRandom();
    private final Map<String, Long> noncesVistos = new ConcurrentHashMap<>();
    private final String accessKeyId;
    private final SecretKeySpec clave;

    private AutenticacionProxy(String accessKeyId, byte[] secreto) {
        this.accessKeyId = accessKeyId;
        this.clave = new SecretKeySpec(secreto, ALGORITMO);
    }

    public static AutenticacionProxy desdeEntorno() {
        String id = System.getenv("SECUREVAULT_ACCESS_KEY_ID");
        String psk = System.getenv("SECUREVAULT_PSK_BASE64");
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}") || psk == null) {
            throw new IllegalArgumentException("Configura SECUREVAULT_ACCESS_KEY_ID y SECUREVAULT_PSK_BASE64");
        }

        byte[] secreto;
        try {
            secreto = Base64.getDecoder().decode(psk);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("SECUREVAULT_PSK_BASE64 debe estar en Base64");
        }
        try {
            if (secreto.length < 32) {
                throw new IllegalArgumentException("La clave compartida debe tener al menos 32 bytes");
            }
            return new AutenticacionProxy(id, secreto);
        } finally {
            Arrays.fill(secreto, (byte) 0);
        }
    }

    public byte[] firmar(byte[] peticion) throws IOException {
        long marca = System.currentTimeMillis();
        byte[] nonceBytes = new byte[16];
        aleatorio.nextBytes(nonceBytes);
        String nonce = Base64.getEncoder().encodeToString(nonceBytes);
        
        JsonObject sobre = new JsonObject();
        sobre.addProperty("accessKeyId", accessKeyId);
        sobre.addProperty("marcaTiempo", marca);
        sobre.addProperty("nonce", nonce);
        sobre.addProperty("contenidoBase64", Base64.getEncoder().encodeToString(peticion));
        sobre.addProperty("hmacBase64", 
                Base64.getEncoder().encodeToString(calcularHmac(marca, nonce, peticion)));
        return JsonRed.escribir(sobre);
    }

    public byte[] verificar(byte[] reenvio) throws IOException {
        JsonObject sobre = JsonRed.leerObjeto(reenvio);
        if (sobre.size() != 5 || !accessKeyId.equals(JsonRed.leerTexto(sobre, "accessKeyId"))) {
            throw new IOException("Reenvío sin autenticación válida");
        }
        
        long marca;
        try {
            marca = sobre.get("marcaTiempo").getAsLong();
        } catch (RuntimeException ex){
            throw new IOException("Marca de tiempo inválida");
        }
        
        String nonce = JsonRed.leerTexto(sobre, "nonce");
        byte[] peticion = leerBase64(sobre, "contenidoBase64");
        byte[] firma = leerBase64(sobre, "hmacBase64");
        
        if (firma.length != 32 || !MessageDigest.isEqual(calcularHmac(marca, nonce, 
                peticion), firma)) {
            throw new IOException("Reenvío sin autenticación válida");
        }
        
        long ahora = System.currentTimeMillis();
        if(Math.abs(ahora - marca) > VENTANA_MS) {
            throw new IOException("Reenvio fuera de tiempo");
        }
        
        noncesVistos.values().removeIf(visto -> ahora - visto > VENTANA_MS);
        if (noncesVistos.putIfAbsent(nonce, ahora) != null) {
            throw new IOException("Reenvio repetido");
        }
        
        return peticion;
    }

    private byte[] calcularHmac(long marca, String nonce, byte[] peticion) 
            throws IOException {
        try {
            Mac mac = Mac.getInstance(ALGORITMO);
            mac.init(clave);
            mac.update(CONTEXTO);
            mac.update(accessKeyId.getBytes(StandardCharsets.US_ASCII));
            mac.update((byte) 0);
            mac.update(nonce.getBytes(StandardCharsets.US_ASCII));
            mac.update((byte)0);
            mac.update(Long.toString(marca).getBytes(StandardCharsets.US_ASCII));
            mac.update((byte) 0);
            return mac.doFinal(peticion);
        } catch (GeneralSecurityException ex) {
            throw new IOException("No se pudo autenticar el reenvío", ex);
        }
    }

    private static byte[] leerBase64(JsonObject sobre, String campo) throws IOException {
        try {
            return Base64.getDecoder().decode(JsonRed.leerTexto(sobre, campo));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Reenvío con Base64 inválido");
        }
    }
}