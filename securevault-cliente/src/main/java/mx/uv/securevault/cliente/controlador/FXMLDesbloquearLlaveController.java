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
import mx.uv.securevault.common.seguridad.Memoria;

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
    private boolean cerrada;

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
        if (proteccion.length == 0) {
            estado.setText("Ingresa la contraseña de protección de la llave.");
            return;
        }
        final byte[] contenido = datos.clone();
        tarea = new Task<byte[]>() {
            @Override
            protected byte[] call() throws IOException, GeneralSecurityException {
                try {
                    return GestorLlavesCliente.local().firmar(usuario, proteccion, contenido);
                } finally {
                    Memoria.limpiar(proteccion);
                    Memoria.limpiar(contenido);
                }
            }
        };
        firmar.setDisable(true);
        campoContrasenia.setDisable(true);
        estado.setText("Desbloqueando y firmando…");
        tarea.setOnSucceeded(this::firmaCompletada);
        tarea.setOnFailed(this::firmaFallida);
        Thread hilo = new Thread(tarea, "securevault-firma");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void firmaCompletada(javafx.concurrent.WorkerStateEvent evento) {
        byte[] recibida = tarea.getValue();
        tarea = null;
        if (!cerrada && ventana.isShowing()) {
            firma = recibida;
            ventana.close();
        } else {
            Memoria.limpiar(recibida);
        }
    }

    private void firmaFallida(javafx.concurrent.WorkerStateEvent evento) {
        Throwable fallo = tarea.getException();
        tarea = null;
        if (cerrada) {
            return;
        }
        String mensaje = "Contraseña incorrecta o llave inválida para este usuario.";
        if (fallo instanceof IOException) {
            mensaje = "Revisa el archivo de llaves indicado en usuario.llaves y la entrada de este usuario.";
        }
        estado.setText(mensaje);
        firmar.setDisable(false);
        campoContrasenia.setDisable(false);
    }

    @FXML
    private void cancelar() {
        ventana.close();
    }

    public void limpiar() {
        cerrada = true;
        contrasenia.limpiar();
        campoContrasenia.clear();
        Memoria.limpiar(datos);
        Memoria.limpiar(firma);
        datos = null;
        firma = null;
    }

    public Optional<byte[]> resultado() {
        byte[] resultado = firma;
        firma = null;
        Optional<byte[]> recibida = Optional.ofNullable(resultado);
        return recibida;
    }
}
