package mx.uv.securevault.cliente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.nio.file.Paths;
import mx.uv.securevault.cliente.configuracion.ConfiguracionCliente;
import mx.uv.securevault.common.red.RespuestaRed;
import java.io.IOException;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.ActionEvent;
import javafx.geometry.Rectangle2D;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import mx.uv.securevault.cliente.acceso.ServicioAccesoCliente;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.controlador.FXMLAuditorController;
import mx.uv.securevault.cliente.controlador.FXMLLoginController;
import mx.uv.securevault.cliente.controlador.FXMLOperadorController;
import mx.uv.securevault.cliente.controlador.FXMLSupervisorController;

/**
 *
 * @author gaels
 */
public final class SecurevaultCliente extends Application {
    public static void main(String[] args) {
        try {
            Path archivo = null;
            boolean ping = false;
            for (String argumento : args) {
                if ("--ping".equals(argumento)) {
                    ping = true;
                } else if (archivo == null) {
                    archivo = Paths.get(argumento);
                } else {
                    throw new IllegalArgumentException("Uso: SecurevaultCliente [cliente.properties] [--ping]");
                }
            }
            ConfiguracionCliente.iniciar(archivo);
            if (ping) {
                probarDesdeConsola();
            } else {
                Application.launch(SecurevaultCliente.class, args);
            }
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("No se pudo cargar la configuración del Cliente: " + ex.getMessage());
            System.exit(1);
        }
    }

    public static RespuestaRed enviarPing() throws IOException {
        RespuestaRed respuesta = new ServicioAccesoCliente().probarConexion();
        return respuesta;
    }

    public static String mensajeDe(RespuestaRed respuesta) {
        final String MENSAJE_DEFECTO = "El servidor devolvió una respuesta incompleta o inválida.";

        if (respuesta == null) {
            return MENSAJE_DEFECTO;
        }

        String mensajeRecibido = extraerMensaje(respuesta);
        if (mensajeRecibido != null && !mensajeRecibido.trim().isEmpty()) {
            return mensajeRecibido;
        }
        return MENSAJE_DEFECTO;
    }

    private static String extraerMensaje(RespuestaRed respuesta) {
        if (!respuesta.isOk()) {
            RespuestaRed.ErrorRed error = respuesta.getError();
            if (error != null) {
                return error.getMensaje();
            }
            return null;
        }

        JsonObject datos = respuesta.getDatos();
        if (datos == null) {
            return null;
        }

        JsonElement campo = datos.get("mensaje");
        if (campo != null && campo.isJsonPrimitive() && campo.getAsJsonPrimitive().isString()) {
            return campo.getAsString();
        }
        return null;
    }

    private static void probarDesdeConsola() {
        try {
            RespuestaRed respuesta = enviarPing();
            if (!respuesta.isOk()) {
                System.err.println(respuesta.getError().getCodigo() + " - " + mensajeDe(respuesta));
                System.exit(1);
            }
            System.out.println(mensajeDe(respuesta) + " - " + respuesta.getIdSolicitud());
        } catch (IOException ex) {
            System.err.println("No se pudo completar la conexión con el proxy");
            System.exit(1);
        }
    }

    private final ServicioAccesoCliente servicio = new ServicioAccesoCliente();
    private final Timeline reloj = new Timeline(new KeyFrame(Duration.seconds(1), this::comprobarSesion));
    private Stage ventana;
    private Scene login;
    private FXMLLoginController controlLogin;
    private SesionCliente sesion;
    private Task<String> cierre;
    private boolean salirAlCerrar;
    private Runnable limpiezaPerfil;
    private FXMLOperadorController operadorActivo;
    private FXMLSupervisorController supervisorActivo;
    private FXMLAuditorController auditorActivo;

    @Override
    public void start(Stage ventana) throws IOException {
        this.ventana = ventana;
        FXMLLoader carga = cargar("FXMLLogin.fxml");
        Parent contenido = carga.load();
        controlLogin = carga.getController();
        login = new Scene(contenido, 500, 460);
        controlLogin.configurar(servicio, this::abrirPerfil);
        reloj.setCycleCount(Timeline.INDEFINITE);
        ventana.setTitle("SecureVault");
        ventana.setOnCloseRequest(this::solicitarSalida);
        ventana.setOnHidden(this::limpiarSecretos);
        volverAlLogin("");
        ventana.show();
    }

    private void abrirPerfil(SesionCliente nueva) {
        sesion = nueva;
        try {
            FXMLLoader carga = cargar(sesion.getRol().getVista());
            Parent contenido = carga.load();
            configurarPerfil(carga.getController());
            Scene perfil = new Scene(contenido);
            if (sesion.getRol() == RolCliente.SUPERVISOR) {
                mostrarVista(perfil, 940, 880);
            } else if (sesion.getRol() == RolCliente.OFICIAL_SEGURIDAD) {
                mostrarVista(perfil, 920, 860);
            } else {
                mostrarVista(perfil, 760, 880);
            }
            reloj.playFromStart();
        } catch (IOException | RuntimeException ex) {
            cerrarSesion();
        }
    }

    private void configurarPerfil(Object control) {
        if (control instanceof FXMLOperadorController) {
            FXMLOperadorController operador = (FXMLOperadorController) control;
            operadorActivo = operador;
            operador.configurarSesion(sesion, this::cerrarSesion, this::sesionNoValida);
            limpiezaPerfil = operador::limpiar;
        } else if (control instanceof FXMLSupervisorController) {
            FXMLSupervisorController supervisor = (FXMLSupervisorController) control;
            supervisorActivo = supervisor;
            supervisor.configurarSesion(sesion, this::cerrarSesion, this::sesionNoValida);
            limpiezaPerfil = supervisor::limpiar;
        } else if (control instanceof FXMLAuditorController) {
            FXMLAuditorController auditor = (FXMLAuditorController) control;
            auditorActivo = auditor;
            auditor.configurarSesion(sesion, this::cerrarSesion, this::sesionNoValida);
            limpiezaPerfil = auditor::limpiar;
        } else {
            throw new IllegalStateException("Vista de sesión inválida");
        }
    }

    private FXMLLoader cargar(String nombre) {
        return new FXMLLoader(SecurevaultCliente.class.getResource("/vistas/" + nombre));
    }

    private void volverAlLogin(String mensaje) {
        limpiarPerfil();
        reloj.stop();
        controlLogin.limpiarSecretos();
        controlLogin.mostrarError(mensaje);
        login.getRoot().setDisable(false);
        mostrarVista(login, 500, 500);
    }

    private void mostrarVista(Scene vista, int ancho, int alto) {
        Rectangle2D pantalla = Screen.getPrimary().getVisualBounds();
        ventana.setScene(vista);
        ventana.setWidth(Math.min(ancho, pantalla.getWidth()));
        ventana.setHeight(Math.min(alto, pantalla.getHeight() * 0.9));
        ventana.centerOnScreen();
    }

    private void cerrarSesion() {
        if (sesion == null || cierre != null) {
            return;
        }
        if (operacionPendiente()) {
            avisarOperacion("Espera a que termine la operación antes de cerrar sesión.");
            return;
        }
        if (operadorActivo != null && !operadorActivo.confirmarCierre()) {
            salirAlCerrar = false;
            return;
        }
        reloj.stop();
        limpiarPerfil();
        final SesionCliente actual = sesion;
        sesion = null;
        Node identidad = ventana.getScene().lookup("#identidad-sesion");
        if (identidad instanceof Label) {
            ((Label) identidad).setText("Cerrando sesión…");
        }
        ventana.getScene().getRoot().setDisable(true);
        cierre = new Task<String>() {
            @Override
            protected String call() {
                return servicio.cerrar(actual);
            }
        };
        cierre.setOnSucceeded(this::cierreCompletado);
        cierre.setOnFailed(this::cierreFallido);
        Thread hilo = new Thread(cierre, "securevault-logout");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void cierreCompletado(WorkerStateEvent evento) {
        terminarCierre(cierre.getValue());
    }

    private void cierreFallido(WorkerStateEvent evento) {
        terminarCierre("Sesión cerrada en este equipo; no se pudo confirmar la revocación en el servidor.");
    }

    private void terminarCierre(String mensaje) {
        cierre = null;
        if (salirAlCerrar) {
            ventana.setOnCloseRequest(null);
            ventana.close();
        } else {
            volverAlLogin(mensaje);
        }
    }

    private void comprobarSesion(ActionEvent evento) {
        if (sesion != null && sesion.expirada() && !operacionPendiente()) {
            String mensaje = "La sesión expiró. Inicia sesión nuevamente.";
            if (operadorActivo != null && operadorActivo.tieneRegistroSinConfirmar()) {
                mensaje += " El resultado de la última orden quedó sin confirmar.";
            }
            sesion.close();
            sesion = null;
            volverAlLogin(mensaje);
        }
    }

    private void solicitarSalida(WindowEvent evento) {
        if (controlLogin.estaOcupado() || cierre != null || operacionPendiente()) {
            evento.consume();
            if (operacionPendiente()) {
                avisarOperacion("Espera a que termine la operación para cerrar la aplicación.");
            } else {
                controlLogin.mostrarError("Espera a que termine la solicitud para cerrar la aplicación.");
            }
        } else if (sesion != null) {
            evento.consume();
            salirAlCerrar = true;
            cerrarSesion();
        }
    }

    private void limpiarSecretos(WindowEvent evento) {
        limpiarPerfil();
        reloj.stop();
        controlLogin.limpiarSecretos();
        if (sesion != null) {
            sesion.close();
            sesion = null;
        }
    }

    private void limpiarPerfil() {
        if (limpiezaPerfil != null) {
            limpiezaPerfil.run();
            limpiezaPerfil = null;
        }
        operadorActivo = null;
        supervisorActivo = null;
        auditorActivo = null;
    }

    private boolean operacionPendiente() {
        boolean pendiente = (operadorActivo != null && operadorActivo.estaOcupado())
                || (supervisorActivo != null && supervisorActivo.estaOcupado())
                || (auditorActivo != null && auditorActivo.estaOcupado());
        return pendiente;
    }

    private void avisarOperacion(String mensaje) {
        if (operadorActivo != null) {
            operadorActivo.mostrarAviso(mensaje);
        } else if (supervisorActivo != null) {
            supervisorActivo.mostrarAviso(mensaje);
        } else if (auditorActivo != null) {
            auditorActivo.mostrarAviso(mensaje);
        }
    }

    private void sesionNoValida(String mensaje) {
        if (sesion != null) {
            sesion.close();
            sesion = null;
        }
        volverAlLogin(mensaje);
    }
}
