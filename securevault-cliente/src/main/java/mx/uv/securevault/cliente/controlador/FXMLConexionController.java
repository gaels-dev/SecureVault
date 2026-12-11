package mx.uv.securevault.cliente.controlador;

import java.io.IOException;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import mx.uv.securevault.cliente.SecurevaultCliente;
import mx.uv.securevault.common.red.RespuestaRed;

/**
 *
 * @author gaels
 */
public final class FXMLConexionController {
    @FXML private Button probar;
    @FXML private Label estado;

    @FXML
    private void probarConexion() {
        Task<RespuestaRed> tarea = new Task<RespuestaRed>() {
            @Override
            protected RespuestaRed call() throws IOException {
                return SecurevaultCliente.enviarPing();
            }
        };
        probar.setDisable(true);
        estado.setText("Probando conexión…");
        tarea.setOnSucceeded(evento -> {
            estado.setText(SecurevaultCliente.mensajeDe(tarea.getValue()));
            probar.setDisable(false);
        });
        tarea.setOnFailed(evento -> {
            estado.setText("No se pudo completar la conexión con el proxy.");
            probar.setDisable(false);
        });
        Thread hilo = new Thread(tarea, "securevault-ping");
        hilo.setDaemon(true);
        hilo.start();
    }
}
