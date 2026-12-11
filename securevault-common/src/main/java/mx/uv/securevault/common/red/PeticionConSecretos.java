package mx.uv.securevault.common.red;

import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import mx.uv.securevault.common.seguridad.Memoria;

public final class PeticionConSecretos implements AutoCloseable {
    private final MensajeRed solicitud;
    private final Map<String, char[]> secretos = new LinkedHashMap<>();
    private boolean cerrada;

    public PeticionConSecretos(TipoAccion accion, JsonObject datos) {
        this(UUID.randomUUID().toString(), accion, datos);
    }

    public PeticionConSecretos(String idSolicitud, TipoAccion accion, JsonObject datos) {
        solicitud = new MensajeRed(idSolicitud, accion, datos);
    }

    public void agregar(String campo, char[] valor) {
        if (cerrada || campo == null || !campo.matches("[A-Za-z][A-Za-z0-9]*")
                || valor == null || secretos.containsKey(campo) || solicitud.getDatos().has(campo)) {
            throw new IllegalArgumentException("Campo secreto inválido");
        }
        secretos.put(campo, valor);
    }

    public MensajeRed getSolicitud() {
        return solicitud;
    }

    byte[] serializar() throws IOException {
        if (cerrada) {
            throw new IllegalStateException("La petición ya fue consumida");
        }
        BufferSecreto salida = new BufferSecreto(capacidad());
        try {
            JsonObject cabecera = new JsonObject();
            cabecera.addProperty("version", solicitud.getVersion());
            cabecera.addProperty("idSolicitud", solicitud.getIdSolicitud());
            cabecera.addProperty("accion", solicitud.getAccion().name());
            byte[] prefijo = JsonRed.escribir(cabecera);
            salida.write(prefijo, 0, prefijo.length - 1);
            salida.write(",\"datos\":".getBytes(StandardCharsets.US_ASCII));
            escribirDatos(salida);
            salida.write('}');
            return salida.toByteArray();
        } finally {
            salida.limpiar();
        }
    }

    private int capacidad() {
        int bytes = JsonRed.escribir(solicitud).length + 512;
        for (Map.Entry<String, char[]> campo : secretos.entrySet()) {
            bytes = Math.addExact(bytes, Math.addExact(campo.getKey().length() + 8,
                    Math.multiplyExact(campo.getValue().length, 6)));
        }
        return bytes;
    }

    private void escribirDatos(BufferSecreto salida) throws IOException {
        JsonObject datos = solicitud.getDatos();
        byte[] inicio = JsonRed.escribir(datos);
        salida.write(inicio, 0, inicio.length - 1);
        boolean separador = datos.size() > 0;
        for (Map.Entry<String, char[]> campo : secretos.entrySet()) {
            if (separador) {
                salida.write(',');
            }
            salida.write(JsonRed.escribir(campo.getKey()));
            salida.write(':');
            escribirSecreto(salida, campo.getValue());
            separador = true;
        }
        salida.write('}');
    }

    static byte[] escribirCampo(JsonObject objeto, String campo, char[] valor) throws IOException {
        byte[] inicio = JsonRed.escribir(objeto);
        BufferSecreto salida = new BufferSecreto(inicio.length + campo.length() + valor.length * 6 + 8);
        try {
            salida.write(inicio, 0, inicio.length - 1);
            if (objeto.size() > 0) {
                salida.write(',');
            }
            salida.write(JsonRed.escribir(campo));
            salida.write(':');
            escribirSecreto(salida, valor);
            salida.write('}');
            return salida.toByteArray();
        } finally {
            salida.limpiar();
        }
    }

    private static void escribirSecreto(BufferSecreto salida, char[] valor) throws IOException {
        char[] escapado = new char[valor.length * 6 + 2];
        ByteBuffer utf8 = null;
        try {
            int longitud = escapar(valor, escapado);
            utf8 = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(escapado, 0, longitud));
            salida.write(utf8.array(), utf8.position(), utf8.remaining());
        } finally {
            Memoria.limpiar(escapado);
            if (utf8 != null && utf8.hasArray()) {
                Memoria.limpiar(utf8.array());
            }
        }
    }

    private static int escapar(char[] valor, char[] destino) {
        int posicion = 0;
        destino[posicion++] = '"';
        for (char caracter : valor) {
            if (caracter == '"' || caracter == '\\') {
                destino[posicion++] = '\\';
                destino[posicion++] = caracter;
            } else if (caracter < 32) {
                destino[posicion++] = '\\';
                destino[posicion++] = 'u';
                destino[posicion++] = '0';
                destino[posicion++] = '0';
                destino[posicion++] = Character.forDigit(caracter >>> 4, 16);
                destino[posicion++] = Character.forDigit(caracter & 15, 16);
            } else {
                destino[posicion++] = caracter;
            }
        }
        destino[posicion++] = '"';
        return posicion;
    }

    @Override
    public void close() {
        for (char[] secreto : secretos.values()) {
            Memoria.limpiar(secreto);
        }
        secretos.clear();
        cerrada = true;
    }

    private static final class BufferSecreto extends ByteArrayOutputStream {
        BufferSecreto(int capacidad) {
            super(capacidad);
        }

        void limpiar() {
            Arrays.fill(buf, (byte) 0);
            reset();
        }
    }
}
