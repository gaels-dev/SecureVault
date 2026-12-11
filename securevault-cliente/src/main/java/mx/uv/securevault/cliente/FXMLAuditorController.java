package mx.uv.securevault.cliente;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

public final class FXMLAuditorController {
    private static final DateTimeFormatter FECHA_UTC =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    @FXML private TableView<RegistroBitacoraDemo> tablaBitacora;
    @FXML private TableColumn<RegistroBitacoraDemo, String> columnaFecha;
    @FXML private TableColumn<RegistroBitacoraDemo, String> columnaUsuario;
    @FXML private TableColumn<RegistroBitacoraDemo, String> columnaAccion;
    @FXML private TableColumn<RegistroBitacoraDemo, String> columnaResultado;
    @FXML private Button verificar;
    @FXML private Label estadoIntegridad;
    @FXML private FXMLSesionController sesionController;

    private Runnable volver;

    void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        sesionController.configurar(sesion, cerrar);
        verificar.setDisable(true);
        tablaBitacora.setDisable(true);
        tablaBitacora.setPlaceholder(new Label("Consulta de bitácora no disponible todavía."));
        estadoIntegridad.setText("La consulta y verificación de la bitácora aún no están disponibles.");
    }

    @FXML
    private void initialize() {
        columnaFecha.setCellValueFactory(celda -> new ReadOnlyStringWrapper(FECHA_UTC.format(celda.getValue().fecha())));
        columnaUsuario.setCellValueFactory(celda -> new ReadOnlyStringWrapper(celda.getValue().usuario()));
        columnaAccion.setCellValueFactory(celda -> new ReadOnlyStringWrapper(celda.getValue().accion()));
        columnaResultado.setCellValueFactory(celda -> new ReadOnlyStringWrapper(celda.getValue().resultado()));
    }

    void configurar(List<RegistroBitacoraDemo> eventos, Runnable volver) {
        this.volver = volver;
        tablaBitacora.getItems().setAll(eventos);
        verificar.setDisable(eventos.isEmpty());
    }

    @FXML
    private void verificarIntegridad() {
        int total = tablaBitacora.getItems().size();
        estadoIntegridad.setText("Resultado simulado: integridad correcta. Eventos de prueba: " + total + ".");
    }

    @FXML
    private void cerrarSesion() {
        volver.run();
    }
}
