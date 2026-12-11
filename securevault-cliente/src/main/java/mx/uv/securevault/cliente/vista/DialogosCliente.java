package mx.uv.securevault.cliente.vista;

import java.io.IOException;
import java.util.Optional;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import mx.uv.securevault.cliente.controlador.FXMLDesbloquearLlaveController;

/**
 *
 * @author gaels
 */
public final class DialogosCliente {
    @FunctionalInterface
    public interface Firmador {
        Optional<byte[]> firmar(Window propietario, String usuario, byte[] datos) throws IOException;
    }

    private DialogosCliente() {
    }

    public static Optional<byte[]> firmar(Window propietario, String usuario, byte[] datos) throws IOException {
        FXMLLoader carga = new FXMLLoader(DialogosCliente.class.getResource("/vistas/FXMLDesbloquearLlave.fxml"));
        Parent contenido = carga.load();
        FXMLDesbloquearLlaveController control = carga.getController();
        Stage ventana = new Stage();
        ventana.initOwner(propietario);
        ventana.initModality(Modality.WINDOW_MODAL);
        ventana.setTitle("Firmar operación");
        ventana.setScene(new Scene(contenido, 440, 250));
        control.configurar(ventana, usuario, datos);
        try {
            ventana.showAndWait();
            Optional<byte[]> firma = control.resultado();
            return firma;
        } finally {
            control.limpiar();
        }
    }

    public static void mostrarConexion(Stage ventana) throws IOException {
        Parent contenido = FXMLLoader.load(DialogosCliente.class.getResource("/vistas/FXMLConexion.fxml"));
        ventana.setTitle("SecureVault");
        ventana.setScene(new Scene(contenido, 360, 140));
        ventana.show();
    }
}
