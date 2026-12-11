package mx.uv.securevault.cliente.acceso;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.KeyPair;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.seguridad.CifradorRSA;

/**
 *
 * @author gaels
 */
public final class ProxyAccesoPrueba implements AutoCloseable {
    public static final String CONTRASENIA = "Clave-ñ-\"-\\-\ud83d\udd10";
    private final KeyPair llaves = CifradorRSA.generarParLlaves();
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(30000);
    private final Map<String, String> intentos = new HashMap<>();
    private final Map<String, String> sesiones = new HashMap<>();
    private final AtomicReference<Throwable> fallo = new AtomicReference<>();
    private final ServerSocket servidor;
    private final Thread hilo;

    public ProxyAccesoPrueba() throws IOException {
        servidor = new ServerSocket(0, 16, InetAddress.getLoopbackAddress());
        hilo = new Thread(new Runnable() {
            @Override
            public void run() {
                escuchar();
            }
        }, "proxy-acceso-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public ServicioAccesoCliente servicio() {
        return new ServicioAccesoCliente(new ClienteSeguro(llaves.getPublic(), servidor.getLocalPort()));
    }

    public int getPuerto() {
        return servidor.getLocalPort();
    }

    public void guardarPublica(java.nio.file.Path archivo) throws IOException {
        CifradorRSA.guardarPublicaPEM(llaves.getPublic(), archivo);
    }

    private void escuchar() {
        while (!servidor.isClosed()) {
            try (Socket socket = servidor.accept()) {
                socket.setSoTimeout(3000);
                CanalSeguro.PeticionAbierta abierta = CanalSeguro.abrirPeticion(
                        CanalSeguro.TRAMA.leer(socket.getInputStream()), llaves.getPrivate(), repeticiones);
                MensajeRed solicitud = JsonRed.leer(abierta.getMensaje());
                RespuestaRed respuesta = responder(solicitud);
                if (respuesta != null) {
                    CanalSeguro.TRAMA.escribir(socket.getOutputStream(),
                            CanalSeguro.cifrarRespuesta(JsonRed.escribir(respuesta), abierta.getClave()));
                }
            } catch (IOException | RuntimeException ex) {
                if (!servidor.isClosed()) {
                    fallo.compareAndSet(null, ex);
                }
            }
        }
    }

    private RespuestaRed responder(MensajeRed solicitud) {
        switch (solicitud.getAccion()) {
            case PING:
                JsonObject datos = new JsonObject();
                datos.addProperty("mensaje", "Servidor disponible");
                return RespuestaRed.exito(solicitud, datos);
            case LOGIN:
                return login(solicitud);
            case VERIFICAR_MFA:
                return verificar(solicitud);
            case LOGOUT:
                return cerrar(solicitud);
            default:
                return RespuestaRed.error(solicitud, "ACCION_NO_SOPORTADA", "No disponible");
        }
    }

    private RespuestaRed login(MensajeRed solicitud) {
        JsonObject datos = solicitud.getDatos();
        String usuario = datos.get("usuario").getAsString();
        if ("sin-respuesta".equals(usuario)) {
            return null;
        }
        if ("bloqueado".equals(usuario)) {
            return RespuestaRed.error(solicitud, "CUENTA_BLOQUEADA", "Cuenta bloqueada temporalmente");
        }
        if (!CONTRASENIA.equals(datos.get("contrasena").getAsString())) {
            return RespuestaRed.error(solicitud, "CREDENCIALES_INVALIDAS", "Usuario o contraseña incorrectos");
        }
        String referencia = UUID.randomUUID().toString();
        intentos.put(referencia, usuario);
        JsonObject respuesta = new JsonObject();
        respuesta.addProperty("tokenMfa", referencia);
        respuesta.addProperty("correoOculto", "p***@ejemplo.test");
        if (!"malformado".equals(usuario)) {
            respuesta.addProperty("expiraEnSegundos", 120);
        }
        return RespuestaRed.exito(solicitud, respuesta);
    }

    private RespuestaRed verificar(MensajeRed solicitud) {
        JsonObject datos = solicitud.getDatos();
        String referencia = datos.get("tokenMfa").getAsString();
        String usuario = intentos.get(referencia);
        if (usuario == null || "agotado".equals(usuario)) {
            return RespuestaRed.error(solicitud, "CODIGO_EXPIRADO", "Inicia sesión nuevamente");
        }
        if (!"482913".equals(datos.get("codigo").getAsString())) {
            return RespuestaRed.error(solicitud, "CODIGO_INVALIDO", "Código incorrecto. Intentos restantes: 2");
        }
        intentos.remove(referencia);
        JsonObject respuesta = datosSesion(usuario, RolCliente.SUPERVISOR);
        if ("rol-desconocido".equals(usuario)) {
            respuesta.addProperty("rol", "INVITADO");
        }
        sesiones.put(respuesta.get("token").getAsString(), usuario);
        return RespuestaRed.exito(solicitud, respuesta);
    }

    public static JsonObject datosSesion(String usuario, RolCliente rol) {
        JsonObject respuesta = new JsonObject();
        respuesta.addProperty("token", UUID.randomUUID().toString());
        respuesta.addProperty("idUsuario", 65);
        respuesta.addProperty("usuario", usuario);
        respuesta.addProperty("rol", rol.name());
        respuesta.addProperty("expiraEnSegundos", 1800);
        return respuesta;
    }

    private RespuestaRed cerrar(MensajeRed solicitud) {
        String token = solicitud.getDatos().get("token").getAsString();
        String usuario = sesiones.remove(token);
        if ("fallo-cierre".equals(usuario)) {
            return RespuestaRed.error(solicitud, "ERROR_INTERNO", "Error interno");
        }
        if (usuario == null) {
            return RespuestaRed.error(solicitud, "TOKEN_REVOCADO", "La sesión ya fue cerrada");
        }
        return RespuestaRed.exito(solicitud, new JsonObject());
    }

    @Override
    public void close() throws Exception {
        servidor.close();
        hilo.join(2000);
        if (fallo.get() != null) {
            throw new AssertionError("Falló el transporte de prueba", fallo.get());
        }
    }
}
