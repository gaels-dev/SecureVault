package mx.uv.securevault.cliente.auditoria;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.KeyPair;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.CifradorRSA;

/**
 *
 * @author gaels
 */
public final class ProxyAuditoriaPrueba implements AutoCloseable {
    private final KeyPair claves = CifradorRSA.generarParLlaves();
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(30000);
    private final ServerSocket servidor;
    private final Thread hilo;
    private final AtomicReference<Throwable> fallo = new AtomicReference<>();
    private volatile CountDownLatch pausa = new CountDownLatch(0);
    public volatile CountDownLatch recibida = new CountDownLatch(1);
    public volatile String errorConsulta;
    public volatile String errorVerificacion;
    public volatile boolean alterado;
    public volatile boolean ordenAlterada;
    public volatile boolean vacia;
    public volatile boolean omitirOrdenes;
    public volatile boolean duplicarIds;
    public volatile boolean booleanoInvalido;
    public volatile boolean fechaInvalida;
    public volatile long idRegistro = 1;
    public volatile MensajeRed ultima;

    public ProxyAuditoriaPrueba() throws Exception {
        servidor = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        hilo = new Thread(this::escuchar, "proxy-auditoria-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public ServicioAuditoriaCliente servicio() {
        return new ServicioAuditoriaCliente(new ClienteSeguro(claves.getPublic(), servidor.getLocalPort()));
    }

    public void pausar() {
        recibida = new CountDownLatch(1);
        pausa = new CountDownLatch(1);
    }

    public void continuar() {
        pausa.countDown();
    }

    private void escuchar() {
        while (!servidor.isClosed()) {
            try (Socket socket = servidor.accept()) {
                socket.setSoTimeout(5000);
                CanalSeguro.PeticionAbierta abierta = CanalSeguro.abrirPeticion(
                        CanalSeguro.TRAMA.leer(socket.getInputStream()), claves.getPrivate(), repeticiones);
                ultima = JsonRed.leer(abierta.getMensaje());
                if (!ultima.getDatos().has("token")) {
                    throw new AssertionError("Falta el token de sesión");
                }
                recibida.countDown();
                if (!pausa.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("No se liberó la respuesta de prueba");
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
        boolean verificando = peticion.getAccion() == TipoAccion.EJECUTAR_AUDITORIA;
        if (!verificando && peticion.getAccion() != TipoAccion.CONSULTAR_BITACORA) {
            throw new AssertionError("Acción incorrecta");
        }
        String error = errorConsulta;
        if (verificando) {
            error = errorVerificacion;
        }
        if (error != null) {
            return RespuestaRed.error(peticion, error, "Rechazo de prueba: " + error);
        }
        JsonObject datos = new JsonObject();
        JsonArray registros = new JsonArray();
        if (!vacia) {
            registros.add(registro(verificando));
            if (duplicarIds) {
                registros.add(registro(verificando));
            }
        }
        datos.add("registros", registros);
        if (verificando && !omitirOrdenes) {
            JsonArray ordenes = new JsonArray();
            if (!vacia) {
                ordenes.add(orden());
            }
            datos.add("ordenes", ordenes);
        }
        return RespuestaRed.exito(peticion, datos);
    }

    private JsonObject registro(boolean verificando) {
        JsonObject registro = new JsonObject();
        registro.addProperty("id", idRegistro);
        registro.addProperty("fechaHora", "2026-12-10T18:25:30Z");
        if (fechaInvalida) {
            registro.addProperty("fechaHora", "fecha inválida");
        }
        registro.addProperty("evento", "LOGIN");
        registro.addProperty("usuario", "");
        registro.addProperty("detalle", "Detalle completo de un acceso registrado");
        if (verificando) {
            registro.addProperty("ok", !alterado);
            if (booleanoInvalido) {
                registro.addProperty("ok", "true");
            }
            String motivo = "";
            if (alterado) {
                motivo = "Cadena rota: el hash anterior no coincide con el registro previo";
            }
            registro.addProperty("motivo", motivo);
        }
        return registro;
    }

    private JsonObject orden() {
        JsonObject orden = new JsonObject();
        orden.addProperty("idOrden", 1);
        orden.addProperty("estado", "APROBADA");
        orden.addProperty("ok", !ordenAlterada);
        String motivo = "";
        if (ordenAlterada) {
            motivo = "La firma del autorizador no corresponde a la decisión";
        }
        orden.addProperty("motivo", motivo);
        return orden;
    }

    @Override
    public void close() throws Exception {
        continuar();
        servidor.close();
        hilo.join(6000);
        if (fallo.get() != null) {
            throw new AssertionError(fallo.get());
        }
    }
}
