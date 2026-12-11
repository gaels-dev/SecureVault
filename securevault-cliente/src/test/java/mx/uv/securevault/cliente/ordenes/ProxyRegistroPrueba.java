package mx.uv.securevault.cliente.ordenes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.FirmaDigital;
import mx.uv.securevault.common.seguridad.HashSHA256;

/**
 *
 * @author gaels
 */
public final class ProxyRegistroPrueba implements AutoCloseable {
    private final KeyPair canal = CifradorRSA.generarParLlaves();
    private final KeyPair usuario = CifradorRSA.generarParLlaves();
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(30000);
    private final AtomicReference<Throwable> fallo = new AtomicReference<>();
    private final Map<String, String> registros = new HashMap<>();
    private final List<String> ids = new ArrayList<>();
    private final ServerSocket servidor;
    private final Thread hilo;
    private volatile String error;
    private volatile boolean perderRespuesta;
    private volatile boolean respuestaInvalida;
    private volatile MensajeRed ultima;

    public ProxyRegistroPrueba() throws IOException {
        servidor = new ServerSocket(0, 16, InetAddress.getLoopbackAddress());
        hilo = new Thread(new Runnable() {
            @Override
            public void run() { escuchar(); }
        }, "proxy-registro-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public ServicioOrdenesCliente servicio() {
        ServicioOrdenesCliente servicio = new ServicioOrdenesCliente(
                new ClienteSeguro(canal.getPublic(), servidor.getLocalPort()));
        return servicio;
    }

    public byte[] firmar(byte[] datos) {
        byte[] firma = FirmaDigital.firmar(datos, usuario.getPrivate());
        return firma;
    }

    public void perderPrimeraRespuesta() { perderRespuesta = true; }
    public void establecerError(String codigo) { error = codigo; }
    public void devolverRespuestaInvalida() { respuestaInvalida = true; }
    public MensajeRed getUltima() { return ultima; }

    public synchronized int getRegistros() { return registros.size(); }
    public synchronized List<String> getIds() { return new ArrayList<>(ids); }

    private void escuchar() {
        while (!servidor.isClosed()) {
            try (Socket socket = servidor.accept()) {
                socket.setSoTimeout(5000);
                CanalSeguro.PeticionAbierta abierta = CanalSeguro.abrirPeticion(
                        CanalSeguro.TRAMA.leer(socket.getInputStream()), canal.getPrivate(), repeticiones);
                MensajeRed peticion = JsonRed.leer(abierta.getMensaje());
                RespuestaRed respuesta = responder(peticion);
                if (respuesta != null) {
                    byte[] cifrada = CanalSeguro.cifrarRespuesta(JsonRed.escribir(respuesta), abierta.getClave());
                    CanalSeguro.TRAMA.escribir(socket.getOutputStream(), cifrada);
                }
            } catch (Throwable ex) {
                if (!servidor.isClosed()) { fallo.compareAndSet(null, ex); }
            }
        }
    }

    private synchronized RespuestaRed responder(MensajeRed peticion) throws IOException {
        ultima = peticion;
        ids.add(peticion.getIdSolicitud());
        if (peticion.getAccion() != TipoAccion.REGISTRAR_ORDEN) {
            throw new AssertionError("Acción incorrecta");
        }
        if (error != null) {
            return RespuestaRed.error(peticion, error, "Rechazo de prueba: " + error);
        }
        JsonObject datos = peticion.getDatos();
        verificarFirma(datos);
        datos.remove("token");
        String contenido = datos.toString();
        String anterior = registros.get(peticion.getIdSolicitud());
        if (anterior != null && !anterior.equals(contenido)) {
            throw new AssertionError("El reintento cambió el contenido firmado");
        }
        registros.put(peticion.getIdSolicitud(), contenido);
        if (perderRespuesta) {
            perderRespuesta = false;
            return null;
        }
        JsonObject resultado = new JsonObject();
        if (respuestaInvalida) {
            resultado.addProperty("idOrden", "incorrecto");
        } else {
            resultado.addProperty("idOrden", 501);
        }
        return RespuestaRed.exito(peticion, resultado);
    }

    private void verificarFirma(JsonObject datos) throws IOException {
        if (!datos.has("token") || !datos.get("token").isJsonPrimitive()) {
            throw new AssertionError("Falta el token de sesión");
        }
        StringBuilder hashes = new StringBuilder();
        for (JsonElement elemento : datos.getAsJsonArray("documentos")) {
            if (!elemento.isJsonPrimitive() || !elemento.getAsJsonPrimitive().isString()) {
                throw new AssertionError("Los documentos deben enviarse como cadenas Base64");
            }
            if (hashes.length() > 0) { hashes.append(','); }
            hashes.append(HashSHA256.calcularHex(Base64.getDecoder().decode(elemento.getAsString())));
        }
        String cadena = "65|" + datos.get("monto").getAsString() + "|"
                + datos.get("beneficiario").getAsString() + "|" + datos.get("descripcion").getAsString()
                + "|" + datos.get("fechaHora").getAsString() + "|" + hashes;
        byte[] firma = Base64.getDecoder().decode(datos.get("firma").getAsString());
        if (!FirmaDigital.verificar(cadena.getBytes(StandardCharsets.UTF_8), firma, usuario.getPublic())) {
            throw new IOException("Firma incompatible con los datos recibidos");
        }
    }

    @Override
    public void close() throws Exception {
        servidor.close();
        hilo.join(5000);
        if (fallo.get() != null) { throw new AssertionError(fallo.get()); }
    }
}
