package mx.uv.securevault.common.red;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKey;
import mx.uv.securevault.common.seguridad.CifradoHibrido;
import mx.uv.securevault.common.seguridad.CifradorAES;
import mx.uv.securevault.common.seguridad.CriptoException;
import mx.uv.securevault.common.seguridad.Memoria;

public final class CanalSeguro {

    public static final long VENTANA_MS = 30_000;
    /**
     * Tamaño máximo de una trama cifrada, calculado a partir del JSON máximo (12 MiB):
     * el mensaje va en Base64 dentro del JSON interno, éste se cifra con AES-GCM
     * (+28 bytes) y el resultado vuelve a ir en Base64 junto con la clave envuelta.
     * Da unos 21.3 MiB. La longitud se revisa antes de reservar memoria.
     */
    public static final int MAX_TRAMA_BYTES = base64(base64(ConexionLocal.MAX_JSON_BYTES) + 512 + 28) + 1024;
    public static final TramaTcp TRAMA = new TramaTcp(MAX_TRAMA_BYTES);
    private static final SecureRandom ALEATORIO = new SecureRandom();
    private static final Base64.Encoder B64 = Base64.getEncoder();

    private CanalSeguro() {
    }

    public static Sobre cifrarPeticion(byte[] mensaje, PublicKey publicaProxy) {
        SecretKey clave = CifradorAES.generarClave();
        byte[] nonce = new byte[16];
        ALEATORIO.nextBytes(nonce);

        JsonObject interno = new JsonObject();
        interno.addProperty("marcaTiempo", System.currentTimeMillis());
        interno.addProperty("nonce", B64.encodeToString(nonce));
        JsonObject externo = new JsonObject();
        externo.addProperty("version", 1);
        externo.addProperty("claveEnvuelta", B64.encodeToString(CifradoHibrido.envolverClave(clave, publicaProxy)));
        externo.addProperty("datosCifrados", B64.encodeToString(cifrarContenido(interno, mensaje, clave)));
        return new Sobre(clave, JsonRed.escribir(externo));
    }

    private static byte[] cifrarContenido(JsonObject interno, byte[] mensaje, SecretKey clave) {
        byte[] base64 = B64.encode(mensaje);
        char[] caracteres = new char[base64.length];
        byte[] json = null;
        try {
            for (int i = 0; i < base64.length; i++) {
                caracteres[i] = (char) base64[i];
            }
            json = PeticionConSecretos.escribirCampo(interno, "mensajeBase64", caracteres);
            return CifradorAES.cifrar(json, clave);
        } catch (IOException ex) {
            throw new CriptoException("No se pudo preparar el mensaje cifrado", ex);
        } finally {
            Memoria.limpiar(json);
            Memoria.limpiar(base64);
            Memoria.limpiar(caracteres);
        }
    }

    public static byte[] descifrarRespuesta(byte[] trama, SecretKey clave) throws IOException {
        JsonObject externo = JsonRed.leerObjeto(trama);
        if (!esVersion1(externo) || externo.size() != 2) {
            throw new IOException("Respuesta cifrada inválida");
        }
        try {
            return CifradorAES.descifrar(leerBase64(externo, "datosCifrados"), clave);
        } catch (CriptoException e) {
            throw new IOException("La respuesta del proxy no se pudo descifrar", e);
        }
    }

    public static PeticionAbierta abrirPeticion(byte[] trama, PrivateKey privadaProxy,
            ControlRepeticiones repeticiones) throws IOException {
        JsonObject externo = JsonRed.leerObjeto(trama);
        if (!esVersion1(externo) || externo.size() != 3) {
            throw new IOException("Petición cifrada inválida");
        }
        SecretKey clave;
        byte[] interno;
        try {
            clave = CifradoHibrido.desenvolverClave(leerBase64(externo, "claveEnvuelta"), privadaProxy);
            interno = CifradorAES.descifrar(leerBase64(externo, "datosCifrados"), clave);
        } catch (CriptoException e) {
            throw new IOException("Petición cifrada inválida", e);
        }

        JsonObject datos = JsonRed.leerObjeto(interno);
        JsonElement marca = datos.get("marcaTiempo");
        String nonce = JsonRed.leerTexto(datos, "nonce");
        if (datos.size() != 3 || marca == null || !marca.isJsonPrimitive()
                || !marca.getAsJsonPrimitive().isNumber() || nonce.length() > 64) {
            throw new IOException("Petición cifrada inválida");
        }
        repeticiones.verificar(marca.getAsLong(), nonce);
        return new PeticionAbierta(clave, leerBase64(datos, "mensajeBase64"));
    }

    public static byte[] cifrarRespuesta(byte[] respuesta, SecretKey clave) {
        JsonObject externo = new JsonObject();
        externo.addProperty("version", 1);
        externo.addProperty("datosCifrados", B64.encodeToString(CifradorAES.cifrar(respuesta, clave)));
        return JsonRed.escribir(externo);
    }

    private static int base64(long bytes) {
        return (int) (4 * ((bytes + 2) / 3));
    }

    private static boolean esVersion1(JsonObject objeto) {
        JsonElement version = objeto.get("version");
        return version != null && version.isJsonPrimitive() && version.getAsJsonPrimitive().isNumber()
                && "1".equals(version.getAsString());
    }

    private static byte[] leerBase64(JsonObject objeto, String campo) throws IOException {
        try {
            return Base64.getDecoder().decode(JsonRed.leerTexto(objeto, campo));
        } catch (IllegalArgumentException e) {
            throw new IOException("Base64 inválido en " + campo);
        }
    }

    public static final class Sobre {

        private final SecretKey clave;
        private final byte[] trama;

        private Sobre(SecretKey clave, byte[] trama) {
            this.clave = clave;
            this.trama = trama;
        }

        public SecretKey getClave() {
            return clave;
        }

        public byte[] getTrama() {
            return trama.clone();
        }
    }

    public static final class PeticionAbierta {

        private final SecretKey clave;
        private final byte[] mensaje;

        private PeticionAbierta(SecretKey clave, byte[] mensaje) {
            this.clave = clave;
            this.mensaje = mensaje;
        }

        public SecretKey getClave() {
            return clave;
        }

        public byte[] getMensaje() {
            return mensaje.clone();
        }
    }
}
