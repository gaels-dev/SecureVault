package mx.uv.securevault.cliente.vista;

import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/**
 *
 * @author gaels
 */
public final class VentanaPing extends Application {
    @Override
    public void start(Stage ventana) throws IOException {
        mostrar(ventana);
    }

    public static void mostrar(Stage ventana) throws IOException {
        Parent contenido = FXMLLoader.load(VentanaPing.class.getResource("/vistas/FXMLConexion.fxml"));
        ventana.setTitle("SecureVault");
        ventana.setScene(new Scene(contenido, 360, 140));
        ventana.show();
    }
}
