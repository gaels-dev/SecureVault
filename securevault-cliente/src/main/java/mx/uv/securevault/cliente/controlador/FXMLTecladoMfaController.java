package mx.uv.securevault.cliente.controlador;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import mx.uv.securevault.cliente.seguridad.EntradaSecreta;

/**
 *
 * @author gaels
 */
public final class FXMLTecladoMfaController {
    @FXML private Label pin;
    private final EntradaSecreta codigo = new EntradaSecreta(6);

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
    void limpiarCodigo() {
        codigo.limpiar();
        pin.setText("");
    }

    char[] consumir() {
        pin.setText("");
        return codigo.consumir();
    }
}
