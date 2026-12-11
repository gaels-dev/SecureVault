package mx.uv.securevault.cliente.controlador;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Optional;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import mx.uv.securevault.cliente.seguridad.EntradaSecreta;
import mx.uv.securevault.cliente.seguridad.GestorLlavesCliente;

/**
 *
 * @author gaels
 */
public final class FXMLDesbloquearLlaveController {
    @FXML private TextField campoContrasenia;
    @FXML private Label etiquetaUsuario;
    @FXML private Label estado;
    @FXML private Button firmar;
    private final EntradaSecreta contrasenia = new EntradaSecreta(256);
    private String usuario;
    private byte[] datos;
    private byte[] firma;
    private Task<byte[]> tarea;
    private Stage ventana;

    @FXML
    private void initialize() {
        campoContrasenia.addEventFilter(KeyEvent.KEY_TYPED, this::capturar);
        campoContrasenia.addEventFilter(KeyEvent.KEY_PRESSED, this::borrar);
    }

    public void configurar(Stage ventana, String usuario, byte[] datos) {
        this.ventana = ventana;
        this.usuario = usuario;
        this.datos = datos.clone();
        etiquetaUsuario.setText("Llave del usuario " + usuario);
    }

    private void capturar(KeyEvent evento) {
        if (!evento.isControlDown() && !evento.isMetaDown() && tarea == null) {
            String entrada = evento.getCharacter();
            for (int i = 0; i < entrada.length(); i++) {
                if (!Character.isISOControl(entrada.charAt(i))) {
                    contrasenia.agregar(entrada.charAt(i));
                }
            }
            campoContrasenia.setText(contrasenia.mascara());
        }
        evento.consume();
    }

    private void borrar(KeyEvent evento) {
        if (evento.getCode() == KeyCode.BACK_SPACE || evento.getCode() == KeyCode.DELETE) {
            contrasenia.borrarUltimo();
            campoContrasenia.setText(contrasenia.mascara());
            evento.consume();
        }
    }

    @FXML
    private void firmar() {
        if (tarea != null) {
            return;
        }
        final char[] proteccion = contrasenia.consumir();
        campoContrasenia.clear();
        tarea = new Task<byte[]>() {
            @Override
            protected byte[] call() throws IOException, GeneralSecurityException {
                try {
                    return GestorLlavesCliente.local().firmar(usuario, proteccion, datos);
                } finally {
                    java.util.Arrays.fill(proteccion, '\0');
                }
            }
        };
        firmar.setDisable(true);
        estado.setText("Desbloqueando y firmando…");
        tarea.setOnSucceeded(this::firmaCompletada);
        tarea.setOnFailed(this::firmaFallida);
        Thread hilo = new Thread(tarea, "securevault-firma");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void firmaCompletada(javafx.concurrent.WorkerStateEvent evento) {
        if (ventana.isShowing()) {
            firma = tarea.getValue();
            ventana.close();
        }
    }

    private void firmaFallida(javafx.concurrent.WorkerStateEvent evento) {
        Throwable fallo = tarea.getException();
        String mensaje = "Contraseña incorrecta o llave inválida para este usuario.";
        if (fallo instanceof IOException) {
            mensaje = "Revisa el archivo de llaves indicado en usuario.llaves y la entrada de este usuario.";
        }
        estado.setText(mensaje);
        tarea = null;
        firmar.setDisable(false);
    }

    @FXML
    private void cancelar() {
        ventana.close();
    }

    public void limpiar() {
        contrasenia.limpiar();
        campoContrasenia.clear();
    }

    public Optional<byte[]> resultado() {
        return Optional.ofNullable(firma);
    }
}
