package mx.uv.securevault.cliente.controlador;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import mx.uv.securevault.cliente.acceso.SesionCliente;

/**
 *
 * @author gaels
 */
public final class FXMLSesionController {
    @FXML private Label identidad;
    private Runnable cerrar;

    void configurar(SesionCliente sesion, Runnable cerrar) {
        identidad.setText(sesion.getUsuario() + " — " + sesion.getRol().getTitulo());
        this.cerrar = cerrar;
    }

    @FXML
    private void cerrarSesion() {
        cerrar.run();
    }
}
