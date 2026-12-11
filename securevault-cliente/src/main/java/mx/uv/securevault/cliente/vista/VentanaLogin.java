package mx.uv.securevault.cliente.vista;

import java.io.IOException;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import mx.uv.securevault.cliente.acceso.ServicioAccesoCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.controlador.FXMLAuditorController;
import mx.uv.securevault.cliente.controlador.FXMLLoginController;
import mx.uv.securevault.cliente.controlador.FXMLOperadorController;
import mx.uv.securevault.cliente.controlador.FXMLSupervisorController;

/**
 *
 * @author gaels
 */
public final class VentanaLogin extends Application {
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

    @Override
    public void start(Stage ventana) throws IOException {
        this.ventana = ventana;
        FXMLLoader carga = cargar("FXMLLogin.fxml");
        Parent contenido = carga.load();
        controlLogin = carga.getController();
        login = new Scene(contenido, 440, 560);
        controlLogin.configurar(servicio, this::abrirPerfil, this::probarConexion);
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
            ventana.setScene(new Scene(contenido, 700, 720));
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
            supervisor.configurarSesion(sesion, this::cerrarSesion);
            limpiezaPerfil = supervisor::limpiar;
        } else if (control instanceof FXMLAuditorController) {
            FXMLAuditorController auditor = (FXMLAuditorController) control;
            auditor.configurarSesion(sesion, this::cerrarSesion);
            limpiezaPerfil = auditor::limpiar;
        } else {
            throw new IllegalStateException("Vista de sesión inválida");
        }
    }

    private FXMLLoader cargar(String nombre) {
        return new FXMLLoader(VentanaLogin.class.getResource("/vistas/" + nombre));
    }

    private void volverAlLogin(String mensaje) {
        limpiarPerfil();
        reloj.stop();
        controlLogin.limpiarSecretos();
        controlLogin.mostrarError(mensaje);
        login.getRoot().setDisable(false);
        ventana.setScene(login);
    }

    private void cerrarSesion() {
        if (sesion == null || cierre != null) {
            return;
        }
        if (operacionPendiente()) {
            operadorActivo.mostrarAviso("Espera a que termine la operación antes de cerrar sesión.");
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
                operadorActivo.mostrarAviso("Espera a que termine la operación para cerrar la aplicación.");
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

    private void probarConexion() {
        Stage prueba = new Stage();
        prueba.initOwner(ventana);
        try {
            DialogosCliente.mostrarConexion(prueba);
        } catch (IOException ex) {
            controlLogin.mostrarError("No se pudo abrir la prueba de conexión.");
        }
    }

    private void limpiarPerfil() {
        if (limpiezaPerfil != null) {
            limpiezaPerfil.run();
            limpiezaPerfil = null;
        }
        operadorActivo = null;
    }

    private boolean operacionPendiente() {
        boolean pendiente = operadorActivo != null && operadorActivo.estaOcupado();
        return pendiente;
    }

    private void sesionNoValida(String mensaje) {
        if (sesion != null) {
            sesion.close();
            sesion = null;
        }
        volverAlLogin(mensaje);
    }
}
