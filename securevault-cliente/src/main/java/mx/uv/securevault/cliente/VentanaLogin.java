package mx.uv.securevault.cliente;

import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class VentanaLogin extends Application {
    @Override
    public void start(Stage ventana) throws IOException {
        FXMLLoader carga = new FXMLLoader(VentanaLogin.class.getResource("/vistas/FXMLLogin.fxml"));
        Parent contenido = carga.load();
        FXMLLoginController control = carga.getController();
        Scene login = new Scene(contenido, 410, 540);
        control.configurar(rol -> {
            try {
                abrirPerfil(ventana, login, rol);
            } catch (IOException ex) {
                control.mostrarError("No se pudo abrir la vista del perfil.");
            }
        }, () -> probarConexion(ventana, control));

        ventana.setTitle("SecureVault");
        ventana.setOnHidden(evento -> control.limpiarSecretos());
        ventana.setScene(login);
        ventana.show();
    }

    private void abrirPerfil(Stage ventana, Scene login, AccesoDemo.Rol rol) throws IOException {
        if (rol == AccesoDemo.Rol.OPERADOR) {
            FXMLLoader carga = new FXMLLoader(VentanaLogin.class.getResource("/vistas/FXMLOperador.fxml"));
            Parent contenido = carga.load();
            FXMLOperadorController control = carga.getController();
            control.configurar(() -> ventana.setScene(login));
            ventana.setScene(new Scene(contenido, 520, 650));
            return;
        }
        FXMLLoader carga = new FXMLLoader(VentanaLogin.class.getResource("/vistas/FXMLPerfilDemo.fxml"));
        Parent contenido = carga.load();
        FXMLPerfilDemoController control = carga.getController();
        control.configurar(rol, () -> ventana.setScene(login));
        ventana.setScene(new Scene(contenido, 410, 220));
    }

    private void probarConexion(Stage ventana, FXMLLoginController control) {
        Stage prueba = new Stage();
        prueba.initOwner(ventana);
        try {
            VentanaPing.mostrar(prueba);
        } catch (IOException ex) {
            control.mostrarError("No se pudo abrir la prueba de conexión.");
        }
    }
}
