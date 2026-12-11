package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.value.ObservableValue;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.stage.FileChooser;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.ordenes.DatosOrden;
import mx.uv.securevault.cliente.ordenes.DocumentoRespaldo;
import mx.uv.securevault.cliente.ordenes.SolicitudOrden;

/**
 *
 * @author gaels
 */
public final class FXMLOperadorController {
    @FXML private TextField monto;
    @FXML private TextField beneficiario;
    @FXML private TextArea descripcion;
    @FXML private ListView<String> respaldos;
    @FXML private Label nombreRespaldo;
    @FXML private Label estado;
    @FXML private TextArea resumen;
    @FXML private Label etiquetaMonto;
    @FXML private Label etiquetaBeneficiario;
    @FXML private Label etiquetaDescripcion;
    @FXML private Label etiquetaResumen;
    @FXML private Button agregarPendiente;
    @FXML private Button seleccionar;
    @FXML private Button quitar;
    @FXML private Button revisar;
    @FXML private FXMLSesionController sesionController;

    private final List<File> archivos = new ArrayList<>();
    private final List<String> nombres = new ArrayList<>();
    private SesionCliente sesion;
    private SolicitudOrden ordenRevisada;
    private Task<List<DocumentoRespaldo>> tarea;
    private boolean activo = true;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        this.sesion = sesion;
        sesionController.configurar(sesion, cerrar);
        estado.setText("Puedes capturar y revisar la orden. El envío aún no está disponible.");
    }

    @FXML
    private void initialize() {
        etiquetaMonto.setLabelFor(monto);
        etiquetaBeneficiario.setLabelFor(beneficiario);
        etiquetaDescripcion.setLabelFor(descripcion);
        etiquetaResumen.setLabelFor(resumen);
        monto.setTextFormatter(new TextFormatter<String>(DatosOrden::filtrarMonto));
        monto.focusedProperty().addListener(this::alSalirDelMonto);
        monto.textProperty().addListener(this::alEditarOrden);
        beneficiario.textProperty().addListener(this::alEditarOrden);
        descripcion.textProperty().addListener(this::alEditarOrden);
        respaldos.getSelectionModel().selectedIndexProperty().addListener(this::alSeleccionarRespaldo);
    }

    private void alEditarOrden(ObservableValue<? extends String> campo, String anterior, String actual) {
        limpiarRevision();
    }

    private void alSalirDelMonto(ObservableValue<? extends Boolean> campo, Boolean anterior, Boolean actual) {
        if (!actual && !monto.getText().isEmpty()) {
            try {
                String normalizado = DatosOrden.validarMonto(monto.getText()).toPlainString();
                monto.setText(normalizado);
            } catch (IllegalArgumentException ex) {
                monto.clear();
                estado.setText(ex.getMessage());
            }
        }
    }

    private void alSeleccionarRespaldo(ObservableValue<? extends Number> campo, Number anterior, Number actual) {
        quitar.setDisable(tarea != null || actual.intValue() < 0);
    }

    @FXML
    private void seleccionarRespaldo() {
        FileChooser dialogo = new FileChooser();
        dialogo.setTitle("Agregar documentos de respaldo");
        dialogo.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Documentos PDF, JPG, JPEG y PNG", "*.pdf", "*.jpg", "*.jpeg", "*.png",
                "*.PDF", "*.JPG", "*.JPEG", "*.PNG"));
        List<File> elegidos = dialogo.showOpenMultipleDialog(nombreRespaldo.getScene().getWindow());
        if (elegidos != null) {
            agregarArchivos(elegidos);
        }
    }

    void agregarArchivos(List<File> elegidos) {
        if (tarea != null || !activo) {
            return;
        }
        if (archivos.size() + elegidos.size() > 5) {
            estado.setText("Puedes adjuntar como máximo cinco documentos. Quita uno antes de agregar más.");
            return;
        }
        final List<File> nuevos = new ArrayList<>(archivos);
        nuevos.addAll(elegidos);
        revisarEnSegundoPlano(nuevos, false);
    }

    @FXML
    private void quitarRespaldo() {
        int indice = respaldos.getSelectionModel().getSelectedIndex();
        if (indice >= 0 && tarea == null) {
            archivos.remove(indice);
            nombres.remove(indice);
            respaldos.getItems().setAll(nombres);
            actualizarContador();
            limpiarRevision();
            bloquear(false);
        }
    }

    @FXML
    private void revisarOrden() {
        if (sesion == null || sesion.expirada()) {
            estado.setText("Inicia sesión nuevamente para revisar la orden.");
            return;
        }
        revisarEnSegundoPlano(new ArrayList<>(archivos), true);
    }

    private void revisarEnSegundoPlano(final List<File> nuevos, final boolean revision) {
        final DatosOrden datos;
        try {
            if (revision) {
                datos = new DatosOrden(monto.getText(), beneficiario.getText(), descripcion.getText());
            } else {
                datos = null;
            }
        } catch (IllegalArgumentException ex) {
            estado.setText(ex.getMessage());
            return;
        }
        limpiarRevision();
        tarea = new Task<List<DocumentoRespaldo>>() {
            @Override
            protected List<DocumentoRespaldo> call() throws IOException {
                List<DocumentoRespaldo> documentos = SolicitudOrden.leerDocumentos(nuevos);
                return documentos;
            }
        };
        tarea.setOnSucceeded(new EventHandler<WorkerStateEvent>() {
            @Override
            public void handle(WorkerStateEvent evento) {
                revisionCompletada(nuevos, datos);
            }
        });
        tarea.setOnFailed(this::revisionFallida);
        bloquear(true);
        estado.setText("Validando datos y documentos…");
        Thread hilo = new Thread(tarea, "securevault-revision-orden");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void revisionCompletada(List<File> nuevos, DatosOrden datos) {
        if (!activo) {
            tarea = null;
            return;
        }
        List<DocumentoRespaldo> documentos = tarea.getValue();
        tarea = null;
        archivos.clear();
        archivos.addAll(nuevos);
        nombres.clear();
        for (DocumentoRespaldo documento : documentos) {
            nombres.add(documento.toString());
        }
        respaldos.getItems().setAll(nombres);
        actualizarContador();
        bloquear(false);
        if (datos != null) {
            if (sesion == null || sesion.expirada()) {
                estado.setText("La sesión expiró. Inicia sesión nuevamente para revisar la orden.");
                return;
            }
            ordenRevisada = new SolicitudOrden(sesion.getIdUsuario(), datos, documentos);
            resumen.setText(ordenRevisada.resumen());
            estado.setText("Revisión local completa. La orden no se ha enviado; el envío sigue pendiente.");
        } else {
            estado.setText("Respaldos agregados. Completa los datos y revisa la orden.");
        }
    }

    private void revisionFallida(WorkerStateEvent evento) {
        Throwable error = tarea.getException();
        tarea = null;
        if (!activo) {
            return;
        }
        bloquear(false);
        if (error instanceof IllegalArgumentException) {
            estado.setText(error.getMessage());
        } else if (error instanceof IOException) {
            estado.setText("Revisa los respaldos: deben ser accesibles, PDF/JPG/JPEG/PNG y de hasta 1 MiB. "
                    + "No se agregó la selección; los archivos anteriores se conservan.");
        } else {
            estado.setText("No se pudo completar la revisión de la orden.");
        }
    }

    private void bloquear(boolean ocupado) {
        monto.setDisable(ocupado);
        beneficiario.setDisable(ocupado);
        descripcion.setDisable(ocupado);
        seleccionar.setDisable(ocupado || archivos.size() >= 5);
        revisar.setDisable(ocupado);
        quitar.setDisable(ocupado || respaldos.getSelectionModel().getSelectedIndex() < 0);
        agregarPendiente.setDisable(true);
    }

    private void actualizarContador() {
        nombreRespaldo.setText(archivos.size() + " de 5 documentos. Máximo 1 MiB por archivo.");
    }

    private void limpiarRevision() {
        ordenRevisada = null;
        agregarPendiente.setDisable(true);
        estado.setText("");
        resumen.clear();
    }

    public void limpiar() {
        activo = false;
        limpiarRevision();
        monto.clear();
        beneficiario.clear();
        descripcion.clear();
        archivos.clear();
        nombres.clear();
        respaldos.getItems().clear();
        sesion = null;
    }
}
