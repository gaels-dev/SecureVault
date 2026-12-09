package mx.uv.securevault.cliente;

import java.util.Optional;
import java.util.function.Consumer;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

public final class FXMLLoginController {
    @FXML private TextField usuario;
    @FXML private TextField clave;
    @FXML private Label etiquetaUsuario;
    @FXML private Label etiquetaClave;
    @FXML private Label pin;
    @FXML private Label estado;

    private final EntradaSecreta contrasena = new EntradaSecreta(128);
    private final EntradaSecreta codigo = new EntradaSecreta(6);
    private Consumer<AccesoDemo.Rol> abrirPerfil;
    private Runnable probarConexion;

    void configurar(Consumer<AccesoDemo.Rol> abrirPerfil, Runnable probarConexion) {
        this.abrirPerfil = abrirPerfil;
        this.probarConexion = probarConexion;
    }

    @FXML
    private void initialize() {
        etiquetaUsuario.setLabelFor(usuario);
        etiquetaClave.setLabelFor(clave);
        clave.addEventFilter(KeyEvent.KEY_TYPED, this::capturarContrasena);
        clave.addEventFilter(KeyEvent.KEY_PRESSED, evento -> {
            if (evento.getCode() == KeyCode.BACK_SPACE || evento.getCode() == KeyCode.DELETE) {
                contrasena.borrarUltimo();
                clave.setText(contrasena.mascara());
                evento.consume();
            }
        });
    }

    private void capturarContrasena(KeyEvent evento) {
        if (!evento.isControlDown() && !evento.isMetaDown()) {
            String entrada = evento.getCharacter();
            for (int i = 0; i < entrada.length(); i++) {
                char caracter = entrada.charAt(i);
                if (!Character.isISOControl(caracter)) {
                    contrasena.agregar(caracter);
                }
            }
            clave.setText(contrasena.mascara());
        }
        evento.consume();
    }

    @FXML
    private void agregarDigito(ActionEvent evento) {
        Button tecla = (Button) evento.getSource();
        codigo.agregar(tecla.getText().charAt(0));
        pin.setText(codigo.mascara());
    }

    @FXML
    private void borrarDigito() {
        codigo.borrarUltimo();
        pin.setText(codigo.mascara());
    }

    @FXML
    private void limpiarCodigo() {
        codigo.limpiar();
        pin.setText("");
    }

    @FXML
    private void ingresar() {
        Optional<AccesoDemo.Rol> rol = AccesoDemo.autenticar(usuario.getText().trim(),
                contrasena.consumir(), codigo.consumir());
        clave.clear();
        pin.setText("");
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
        contrasena.limpiar();
        clave.clear();
        limpiarCodigo();
    }
}
