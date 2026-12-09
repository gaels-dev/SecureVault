package mx.uv.securevault.cliente;

import javafx.fxml.FXML;
import javafx.scene.control.Label;

public final class FXMLPerfilDemoController {
    @FXML private Label perfil;
    private Runnable volver;

    void configurar(AccesoDemo.Rol rol, Runnable volver) {
        perfil.setText(rol.getTitulo());
        this.volver = volver;
    }

    @FXML
    private void cerrarSesion() {
        volver.run();
    }
}
