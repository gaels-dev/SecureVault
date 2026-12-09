package mx.uv.securevault.cliente;

import java.io.IOException;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import mx.uv.securevault.common.red.RespuestaRed;

public final class VentanaPing extends Application {
    @Override
    public void start(Stage ventana) {
        Button probar = new Button("Probar conexión");
        Label estado = new Label("Listo para probar la conexión con el servidor.");
        estado.setWrapText(true);
        probar.setOnAction(evento -> probarConexion(probar, estado));

        VBox contenido = new VBox(12, probar, estado);
        contenido.setPadding(new Insets(24));
        ventana.setTitle("SecureVault");
        ventana.setScene(new Scene(contenido, 360, 140));
        ventana.show();
    }

    private static void probarConexion(Button probar, Label estado) {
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
