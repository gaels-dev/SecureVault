package mx.uv.securevault.cliente;

import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

public final class VentanaLogin extends Application {
    private final BandejaOrdenesDemo bandeja = new BandejaOrdenesDemo();
    private Stage ventana;
    private Scene login;
    private FXMLLoginController controlLogin;
    private FXMLSupervisorController supervisor;

    @Override
    public void start(Stage ventana) throws IOException {
        this.ventana = ventana;
        FXMLLoader carga = cargar("FXMLLogin.fxml");
        Parent contenido = carga.load();
        controlLogin = carga.getController();
        login = new Scene(contenido, 410, 540);
        controlLogin.configurar(this::abrirPerfil, this::probarConexion);

        ventana.setTitle("SecureVault");
        ventana.setOnHidden(this::limpiarSecretos);
        volverAlLogin();
        ventana.show();
    }

    private void abrirPerfil(AccesoDemo.Rol rol) {
        try {
            if (rol == AccesoDemo.Rol.OPERADOR) {
                FXMLLoader carga = cargar("FXMLOperador.fxml");
                Parent contenido = carga.load();
                FXMLOperadorController control = carga.getController();
                control.configurar(bandeja, rol.getUsuarioDemo(), this::volverAlLogin);
                ventana.setScene(new Scene(contenido, 520, 650));
            } else if (rol == AccesoDemo.Rol.SUPERVISOR) {
                FXMLLoader carga = cargar("FXMLSupervisor.fxml");
                Parent contenido = carga.load();
                supervisor = carga.getController();
                supervisor.configurar(bandeja, rol.getUsuarioDemo(), this::volverAlLogin);
                ventana.setScene(new Scene(contenido, 565, 720));
            } else {
                FXMLLoader carga = cargar("FXMLAuditor.fxml");
                Parent contenido = carga.load();
                FXMLAuditorController control = carga.getController();
                control.configurar(bandeja.bitacora(), this::volverAlLogin);
                ventana.setScene(new Scene(contenido, 680, 435));
            }
        } catch (IOException ex) {
            controlLogin.mostrarError("No se pudo abrir la vista del perfil.");
        }
    }

    private FXMLLoader cargar(String nombre) {
        return new FXMLLoader(VentanaLogin.class.getResource("/vistas/" + nombre));
    }

    private void volverAlLogin() {
        supervisor = null;
        ventana.setScene(login);
    }

    private void limpiarSecretos(WindowEvent evento) {
        controlLogin.limpiarSecretos();
        if (supervisor != null) {
            supervisor.cancelarConfirmacion();
        }
    }

    private void probarConexion() {
        Stage prueba = new Stage();
        prueba.initOwner(ventana);
        try {
            VentanaPing.mostrar(prueba);
        } catch (IOException ex) {
            controlLogin.mostrarError("No se pudo abrir la prueba de conexión.");
        }
    }
}
