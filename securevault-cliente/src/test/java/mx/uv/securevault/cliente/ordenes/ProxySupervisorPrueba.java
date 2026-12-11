package mx.uv.securevault.cliente.ordenes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.FirmaDigital;

/**
 *
 * @author gaels
 */
public final class ProxySupervisorPrueba implements AutoCloseable {
    private final KeyPair claves = CifradorRSA.generarParLlaves();
    private final KeyPair supervisor = CifradorRSA.generarParLlaves();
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
    public volatile String estadoOrden = "PENDIENTE";
    public volatile int operadorId = 8;
    public volatile int codigosEnviados;
    public volatile int decisionesRecibidas;
    public volatile int firmasSolicitadas;
    public volatile String errorDecision;
    public volatile boolean perderRespuestaDecision;
    public volatile boolean respuestaDecisionInvalida;
    public volatile int vigenciaCodigo = 120;
    private String tokenMfa;
    private String operacionMfa;
    private int intentos;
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

    public byte[] firmar(byte[] datos) {
        firmasSolicitadas++;
        byte[] firma = FirmaDigital.firmar(datos, supervisor.getPrivate());
        return firma;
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
                if (respuesta != null) {
                    CanalSeguro.TRAMA.escribir(socket.getOutputStream(),
                            CanalSeguro.cifrarRespuesta(JsonRed.escribir(respuesta), abierta.getClave()));
                }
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
                datos.addProperty("idOperador", operadorId);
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
            case SOLICITAR_MFA_OPERACION:
                return solicitarMfa(peticion);
            case APROBAR_ORDEN:
                return resolver(peticion, "APROBADA");
            case RECHAZAR_ORDEN:
                return resolver(peticion, "RECHAZADA");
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
        orden.addProperty("estado", estadoOrden);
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

    private RespuestaRed solicitarMfa(MensajeRed peticion) {
        if (!"PENDIENTE".equals(estadoOrden)) {
            return RespuestaRed.error(peticion, "ORDEN_YA_RESUELTA", "La orden ya fue resuelta");
        }
        operacionMfa = peticion.getDatos().get("operacion").getAsString();
        if (!("APROBAR".equals(operacionMfa) || "RECHAZAR".equals(operacionMfa))
                || peticion.getDatos().get("idOrden").getAsInt() != 51) {
            throw new AssertionError("Solicitud MFA incompatible con Core");
        }
        tokenMfa = UUID.randomUUID().toString();
        intentos = 3;
        codigosEnviados++;
        JsonObject datos = new JsonObject();
        datos.addProperty("tokenMfa", tokenMfa);
        datos.addProperty("correoOculto", "s***@ejemplo.test");
        datos.addProperty("expiraEnSegundos", vigenciaCodigo);
        return RespuestaRed.exito(peticion, datos);
    }

    private RespuestaRed resolver(MensajeRed peticion, String estado) {
        decisionesRecibidas++;
        JsonObject datos = peticion.getDatos();
        if (errorDecision != null) {
            return RespuestaRed.error(peticion, errorDecision, "Rechazo de prueba: " + errorDecision);
        }
        if (tokenMfa == null || !tokenMfa.equals(datos.get("tokenMfa").getAsString())) {
            return RespuestaRed.error(peticion, "CODIGO_EXPIRADO", "Solicita otro código");
        }
        String operacion = "APROBAR";
        if ("RECHAZADA".equals(estado)) {
            operacion = "RECHAZAR";
        }
        if (!"482913".equals(datos.get("codigo").getAsString()) || !operacion.equals(operacionMfa)) {
            intentos--;
            if (intentos == 0) {
                tokenMfa = null;
                return RespuestaRed.error(peticion, "CODIGO_EXPIRADO", "Se agotaron los intentos");
            }
            return RespuestaRed.error(peticion, "CODIGO_INVALIDO", "Código incorrecto. Intentos restantes: " + intentos);
        }
        tokenMfa = null;
        comprobarFirma(datos, estado);
        estadoOrden = estado;
        if (perderRespuestaDecision) {
            perderRespuestaDecision = false;
            return null;
        }
        JsonObject respuesta = new JsonObject();
        int id = 51;
        if (respuestaDecisionInvalida) {
            id = 99;
        }
        respuesta.addProperty("idOrden", id);
        respuesta.addProperty("estado", estado);
        return RespuestaRed.exito(peticion, respuesta);
    }

    private void comprobarFirma(JsonObject datos, String estado) {
        if (datos.get("idOrden").getAsInt() != 51) {
            throw new AssertionError("Identidad incorrecta");
        }
        String cadena = "51|" + estado + "|" + HashSHA256.calcularHex(new byte[]{1, 2, 3})
                + "|65|" + datos.get("fechaHora").getAsString();
        byte[] firma = Base64.getDecoder().decode(datos.get("firma").getAsString());
        if (!FirmaDigital.verificar(cadena.getBytes(StandardCharsets.UTF_8), firma, supervisor.getPublic())) {
            throw new AssertionError("La firma de decisión no corresponde al contrato de Core");
        }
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
