package mx.uv.securevault.cliente;

import java.io.IOException;
import java.util.Optional;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;

public final class FXMLSupervisorController {
    @FXML private TableView<OrdenDemo> tabla;
    @FXML private TableColumn<OrdenDemo, String> columnaBeneficiario;
    @FXML private TableColumn<OrdenDemo, String> columnaMonto;
    @FXML private TextArea detalle;
    @FXML private Button aprobar;
    @FXML private Button rechazar;
    @FXML private VBox confirmacion;
    @FXML private Label tituloConfirmacion;
    @FXML private Label estado;
    @FXML private FXMLTecladoMfaController tecladoController;

    private BandejaOrdenesDemo bandeja;
    private String usuario;
    private Runnable volver;
    private OrdenDemo.Estado decision;

    @FXML
    private void initialize() {
        columnaBeneficiario.setCellValueFactory(celda -> new ReadOnlyStringWrapper(celda.getValue().beneficiario()));
        columnaMonto.setCellValueFactory(celda -> new ReadOnlyStringWrapper(celda.getValue().importe()));
        confirmacion.managedProperty().bind(confirmacion.visibleProperty());
        tabla.getSelectionModel().selectedItemProperty().addListener(this::mostrarDetalle);
    }

    void configurar(BandejaOrdenesDemo bandeja, String usuario, Runnable volver) {
        this.bandeja = bandeja;
        this.usuario = usuario;
        this.volver = volver;
        tabla.getItems().setAll(bandeja.pendientes());
    }

    private void mostrarDetalle(ObservableValue<? extends OrdenDemo> seleccion, OrdenDemo anterior, OrdenDemo actual) {
        cancelarConfirmacion();
        aprobar.setDisable(actual == null);
        rechazar.setDisable(actual == null);
        detalle.clear();
        if (actual != null) {
            detalle.setText(actual.detalle());
        }
    }

    @FXML
    private void aprobar() {
        iniciarConfirmacion(OrdenDemo.Estado.APROBADA, "Confirmar aprobación de prueba");
    }

    @FXML
    private void rechazar() {
        iniciarConfirmacion(OrdenDemo.Estado.RECHAZADA, "Confirmar rechazo de prueba");
    }

    private void iniciarConfirmacion(OrdenDemo.Estado decision, String titulo) {
        this.decision = decision;
        tecladoController.limpiarCodigo();
        estado.setText("");
        tituloConfirmacion.setText(titulo);
        confirmacion.setVisible(true);
    }

    @FXML
    private void confirmar() {
        OrdenDemo orden = tabla.getSelectionModel().getSelectedItem();
        if (orden == null || decision == null || !orden.pendiente()) {
            cancelarConfirmacion();
            estado.setText("Selecciona una orden pendiente.");
            return;
        }
        if (!AccesoDemo.validarCodigo(tecladoController.consumir())) {
            estado.setText("Código de prueba incorrecto.");
            return;
        }

        OrdenDemo.Estado resultado = decision;
        try {
            Optional<byte[]> firma = DialogoFirma.abrir(estado.getScene().getWindow(),
                    usuario, orden.datosDecision(resultado, usuario));
            if (!firma.isPresent()) {
                estado.setText("Firma cancelada. La orden sigue pendiente.");
                return;
            }
            orden.registrarFirmaSupervisor(firma.get());
        } catch (IOException ex) {
            estado.setText("No se pudo abrir el diálogo de firma.");
            return;
        }
        bandeja.resolver(orden, resultado, usuario);
        cancelarConfirmacion();
        tabla.getSelectionModel().clearSelection();
        tabla.getItems().setAll(bandeja.pendientes());
        estado.setText("Estado de la orden: " + resultado.name());
    }

    @FXML
    void cancelarConfirmacion() {
        decision = null;
        tecladoController.limpiarCodigo();
        confirmacion.setVisible(false);
        estado.setText("");
    }

    @FXML
    private void cerrarSesion() {
        cancelarConfirmacion();
        volver.run();
    }
}
