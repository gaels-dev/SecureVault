package mx.uv.securevault.cliente;

import java.util.Optional;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

public final class FXMLLoginController {
    @FXML private TextField usuario;
    @FXML private TextField campoContrasenia;
    @FXML private Label etiquetaUsuario;
    @FXML private Label etiquetaContrasenia;
    @FXML private Label estado;
    @FXML private FXMLTecladoMfaController tecladoController;

    private final EntradaSecreta contrasenia = new EntradaSecreta(128);
    private Consumer<AccesoDemo.Rol> abrirPerfil;
    private Runnable probarConexion;

    void configurar(Consumer<AccesoDemo.Rol> abrirPerfil, Runnable probarConexion) {
        this.abrirPerfil = abrirPerfil;
        this.probarConexion = probarConexion;
    }

    @FXML
    private void initialize() {
        etiquetaUsuario.setLabelFor(usuario);
        etiquetaContrasenia.setLabelFor(campoContrasenia);
        campoContrasenia.addEventFilter(KeyEvent.KEY_TYPED, this::capturarContrasenia);
        campoContrasenia.addEventFilter(KeyEvent.KEY_PRESSED, this::borrarCaracter);
    }

    private void borrarCaracter(KeyEvent evento) {
        if (evento.getCode() == KeyCode.BACK_SPACE || evento.getCode() == KeyCode.DELETE) {
            contrasenia.borrarUltimo();
            campoContrasenia.setText(contrasenia.mascara());
            evento.consume();
        }
    }

    private void capturarContrasenia(KeyEvent evento) {
        if (!evento.isControlDown() && !evento.isMetaDown()) {
            String entrada = evento.getCharacter();
            for (int i = 0; i < entrada.length(); i++) {
                char caracter = entrada.charAt(i);
                if (!Character.isISOControl(caracter)) {
                    contrasenia.agregar(caracter);
                }
            }
            campoContrasenia.setText(contrasenia.mascara());
        }
        evento.consume();
    }

    @FXML
    private void ingresar() {
        Optional<AccesoDemo.Rol> rol = AccesoDemo.autenticar(usuario.getText().trim(),
                contrasenia.consumir(), tecladoController.consumir());
        campoContrasenia.clear();
        if (rol.isPresent()) {
            usuario.clear();
            estado.setText("");
            abrirPerfil.accept(rol.get());
        } else {
            mostrarError("Usuario, contraseña o código de demostración incorrectos.");
        }
    }

    @FXML
    private void probarConexion() {
        probarConexion.run();
    }

    void mostrarError(String mensaje) {
        estado.setText(mensaje);
    }

    void limpiarSecretos() {
        contrasenia.limpiar();
        campoContrasenia.clear();
        tecladoController.limpiarCodigo();
    }
}
