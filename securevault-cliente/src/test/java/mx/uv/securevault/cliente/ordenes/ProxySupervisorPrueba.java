package mx.uv.securevault.cliente.ordenes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;

/**
 *
 * @author gaels
 */
public final class ProxySupervisorPrueba implements AutoCloseable {
    private final KeyPair claves = CifradorRSA.generarParLlaves();
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(30000);
    private final ServerSocket servidor;
    private final Thread hilo;
    private final AtomicReference<Throwable> fallo = new AtomicReference<>();
    public volatile String error;
    public volatile boolean firmaValida = true;
    public volatile boolean alterarDocumento;
    public volatile boolean cambiarIdentidad;
    public volatile boolean omitirVerificacion;
    public volatile boolean vacia;
    public volatile MensajeRed ultima;
    public final byte[] contenido = "%PDF-1.4 prueba de descarga".getBytes(StandardCharsets.US_ASCII);

    public ProxySupervisorPrueba() throws Exception {
        servidor = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        hilo = new Thread(this::escuchar, "proxy-supervisor-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public ServicioSupervisorCliente servicio() {
        return new ServicioSupervisorCliente(new ClienteSeguro(claves.getPublic(), servidor.getLocalPort()));
    }

    private void escuchar() {
        while (!servidor.isClosed()) {
            try (Socket socket = servidor.accept()) {
                socket.setSoTimeout(5000);
                CanalSeguro.PeticionAbierta abierta = CanalSeguro.abrirPeticion(
                        CanalSeguro.TRAMA.leer(socket.getInputStream()), claves.getPrivate(), repeticiones);
                ultima = JsonRed.leer(abierta.getMensaje());
                if (!ultima.getDatos().has("token")) {
                    throw new AssertionError("Falta autorizar la solicitud");
                }
                RespuestaRed respuesta = responder(ultima);
                CanalSeguro.TRAMA.escribir(socket.getOutputStream(),
                        CanalSeguro.cifrarRespuesta(JsonRed.escribir(respuesta), abierta.getClave()));
            } catch (Throwable ex) {
                if (!servidor.isClosed()) {
                    fallo.compareAndSet(null, ex);
                }
            }
        }
    }

    private RespuestaRed responder(MensajeRed peticion) {
        if (error != null) {
            return RespuestaRed.error(peticion, error, "Error de prueba: " + error);
        }
        JsonObject datos = new JsonObject();
        switch (peticion.getAccion()) {
            case LISTAR_ORDENES:
                JsonArray ordenes = new JsonArray();
                if (!vacia) {
                    ordenes.add(orden());
                }
                datos.add("ordenes", ordenes);
                break;
            case DETALLE_ORDEN:
                datos = orden();
                datos.addProperty("idOperador", 8);
                datos.addProperty("descripcion", "Pago de prueba");
                datos.addProperty("firmaOperador", "AQID");
                if (!omitirVerificacion) {
                    datos.addProperty("firmaOperadorValida", firmaValida);
                }
                datos.addProperty("motivoFirma", "Firma alterada");
                JsonArray documentos = new JsonArray();
                documentos.add(documento());
                datos.add("documentos", documentos);
                break;
            case DESCARGAR_DOCUMENTO:
                datos.addProperty("idDocumento", 12);
                datos.addProperty("tipo", "PDF");
                byte[] bytes = contenido.clone();
                if (alterarDocumento) {
                    bytes[bytes.length - 1] ^= 1;
                }
                datos.addProperty("contenido", Base64.getEncoder().encodeToString(bytes));
                break;
            default:
                throw new AssertionError("Acción inesperada");
        }
        return RespuestaRed.exito(peticion, datos);
    }

    private JsonObject orden() {
        JsonObject orden = new JsonObject();
        int id = 51;
        if (cambiarIdentidad) {
            id = 99;
        }
        orden.addProperty("idOrden", id);
        orden.addProperty("operador", "operador_prueba");
        orden.addProperty("monto", "125.50");
        orden.addProperty("beneficiario", "Beneficiario de prueba");
        orden.addProperty("fechaHora", "2026-12-10 15:25:30.0");
        orden.addProperty("estado", "PENDIENTE");
        return orden;
    }

    private JsonObject documento() {
        JsonObject doc = new JsonObject();
        doc.addProperty("idDocumento", 12);
        doc.addProperty("tipo", "PDF");
        doc.addProperty("tamano", contenido.length);
        doc.addProperty("sha256", HashSHA256.calcularHex(contenido));
        return doc;
    }

    @Override
    public void close() throws Exception {
        servidor.close();
        hilo.join(6000);
        if (fallo.get() != null) {
            throw new AssertionError(fallo.get());
        }
    }
}
