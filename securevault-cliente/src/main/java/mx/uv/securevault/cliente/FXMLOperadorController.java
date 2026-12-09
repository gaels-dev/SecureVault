package mx.uv.securevault.cliente;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;

public final class FXMLOperadorController {
    @FXML private TextField monto;
    @FXML private TextField beneficiario;
    @FXML private TextArea descripcion;
    @FXML private Label nombreRespaldo;
    @FXML private Label estado;
    @FXML private TextArea resumen;
    @FXML private Label etiquetaMonto;
    @FXML private Label etiquetaBeneficiario;
    @FXML private Label etiquetaDescripcion;
    @FXML private Label etiquetaResumen;

    private File respaldo;
    private Runnable volver;

    void configurar(Runnable volver) {
        this.volver = volver;
    }

    private void initialize() {
        etiquetaMonto.setLabelFor(monto);
        etiquetaBeneficiario.setLabelFor(beneficiario);
        etiquetaDescripcion.setLabelFor(descripcion);
        etiquetaResumen.setLabelFor(resumen);
        monto.textProperty().addListener((observable, antes, actual) -> limpiarRevision());
        beneficiario.textProperty().addListener((observable, antes, actual) -> limpiarRevision());
        descripcion.textProperty().addListener((observable, antes, actual) -> limpiarRevision());
    }

    @FXML
    private void seleccionarRespaldo() {
        FileChooser dialogo = new FileChooser();
        dialogo.setTitle("Seleccionar documento de respaldo");
        dialogo.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Documentos PDF, JPG y PNG", "*.pdf", "*.jpg", "*.jpeg", "*.png"));
        File elegido = dialogo.showOpenDialog(nombreRespaldo.getScene().getWindow());
        if (elegido != null) {
            actualizarRespaldo(elegido);
        }
    }

    void actualizarRespaldo(File elegido) {
        respaldo = elegido;
        nombreRespaldo.setText(elegido.getName());
        limpiarRevision();
    }

    @FXML
    private void revisarOrden() {
        limpiarRevision();
        String importe = monto.getText().trim();
        if (!importe.matches("[0-9]+([.,][0-9]{1,2})?")) {
            estado.setText("Escribe un monto válido con hasta dos decimales.");
            return;
        }
        BigDecimal montoOrden = new BigDecimal(importe.replace(',', '.'));
        if (montoOrden.signum() <= 0) {
            estado.setText("El monto debe ser mayor que cero.");
            return;
        }
        String nombre = beneficiario.getText().trim();
        String detalle = descripcion.getText().trim();
        if (nombre.isEmpty() || detalle.isEmpty()) {
            estado.setText("Completa el beneficiario y la descripción.");
            return;
        }
        if (respaldo == null || !Files.isRegularFile(respaldo.toPath()) || !Files.isReadable(respaldo.toPath())) {
            estado.setText("Selecciona un documento de respaldo disponible.");
            return;
        }
        resumen.setText("Monto: " + montoOrden.setScale(2).toPlainString() + " MXN"
                + "\nBeneficiario: " + nombre + "\nDescripción: " + detalle
                + "\nRespaldo: " + respaldo.getName());
        estado.setText("Orden lista para revisión local.");
    }

    private void limpiarRevision() {
        estado.setText("");
        resumen.clear();
    }

    @FXML
    private void cerrarSesion() {
        volver.run();
    }
}
