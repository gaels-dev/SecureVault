package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.util.List;
import javafx.beans.value.ObservableValue;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.ordenes.DecisionOrden;
import mx.uv.securevault.cliente.ordenes.DocumentoOrden;
import mx.uv.securevault.cliente.ordenes.GuardarRespaldo;
import mx.uv.securevault.cliente.ordenes.OrdenSupervisor;
import mx.uv.securevault.cliente.util.ColumnasVista;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class FXMLSupervisorController {
    @FXML private TableView<OrdenSupervisor> tabla;
    @FXML private TableColumn<OrdenSupervisor, String> columnaId;
    @FXML private TableColumn<OrdenSupervisor, String> columnaSolicitante;
    @FXML private TableColumn<OrdenSupervisor, String> columnaBeneficiario;
    @FXML private TableColumn<OrdenSupervisor, String> columnaMonto;
    @FXML private TableColumn<OrdenSupervisor, String> columnaFecha;
    @FXML private TableView<DocumentoOrden> documentos;
    @FXML private TableColumn<DocumentoOrden, String> columnaDocumento;
    @FXML private TableColumn<DocumentoOrden, String> columnaTamanio;
    @FXML private TextArea detalle;
    @FXML private Button aprobar;
    @FXML private Button rechazar;
    @FXML private Button descargar;
    @FXML private VBox confirmacion;
    @FXML private Label tituloConfirmacion;
    @FXML private Label resumenConfirmacion;
    @FXML private Label correoConfirmacion;
    @FXML private Label vigenciaConfirmacion;
    @FXML private Label firmaSolicitante;
    @FXML private Label estado;
    @FXML private FXMLTecladoMfaController tecladoController;
    @FXML private FXMLSesionController sesionController;
    private SesionCliente sesion;
    private boolean activo = true;
    private Task<Void> guardado;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        this.sesion = sesion;
        sesionController.configurar(sesion, cerrar);
        tabla.setPlaceholder(new Label("Consulta pendiente de integrar con Core."));
        estado.setText("La consulta, descarga y resolución requieren las operaciones de Core.");
    }

    @FXML
    private void initialize() {
        ColumnasVista.texto(columnaId, OrdenSupervisor::getIdTexto);
        ColumnasVista.texto(columnaSolicitante, OrdenSupervisor::getSolicitante);
        ColumnasVista.texto(columnaBeneficiario, OrdenSupervisor::getBeneficiario);
        ColumnasVista.texto(columnaMonto, OrdenSupervisor::getMonto);
        ColumnasVista.texto(columnaFecha, OrdenSupervisor::getFechaTexto);
        ColumnasVista.texto(columnaDocumento, DocumentoOrden::getNombre);
        ColumnasVista.texto(columnaTamanio, DocumentoOrden::getTamanioTexto);
        confirmacion.managedProperty().bind(confirmacion.visibleProperty());
        tabla.getSelectionModel().selectedItemProperty().addListener(this::mostrarDetalle);
    }

    void mostrarOrdenes(List<OrdenSupervisor> ordenes) {
        cancelarConfirmacion();
        tabla.getSelectionModel().clearSelection();
        detalle.clear();
        documentos.getItems().clear();
        tabla.getItems().setAll(ordenes);
        tabla.setPlaceholder(new Label("No hay órdenes pendientes."));
        estado.setText("Órdenes recibidas: " + ordenes.size() + ".");
    }

    private void mostrarDetalle(ObservableValue<? extends OrdenSupervisor> campo,
            OrdenSupervisor anterior, OrdenSupervisor actual) {
        cancelarConfirmacion();
        detalle.clear();
        documentos.getItems().clear();
        firmaSolicitante.setText("Firma del solicitante: sin comprobación recibida.");
        aprobar.setDisable(true);
        rechazar.setDisable(true);
        descargar.setDisable(true);
        if (actual != null) {
            detalle.setText(actual.detalle());
            documentos.getItems().setAll(actual.getDocumentos());
            firmaSolicitante.setText("Firma del solicitante: " + actual.getEstadoFirma());
            if (sesion != null && sesion.getIdUsuario() == actual.getSolicitanteId()) {
                estado.setText("No puedes aprobar ni rechazar una orden propia.");
            } else {
                estado.setText("Detalle recibido. La resolución y descarga siguen pendientes de integrar.");
            }
        }
    }

    void prepararConfirmacion(DecisionOrden.Tipo decision) {
        OrdenSupervisor orden = tabla.getSelectionModel().getSelectedItem();
        if (sesion == null || sesion.expirada() || orden == null || orden.getHashFirma() == null
                || sesion.getRol() != RolCliente.SUPERVISOR
                || sesion.getIdUsuario() == orden.getSolicitanteId()
                || !"PENDIENTE".equals(orden.getEstado()) || decision == null) {
            estado.setText("La orden requiere sesión válida, firma verificada y un Supervisor distinto del solicitante.");
            return;
        }
        cancelarConfirmacion();
        tituloConfirmacion.setText("Confirmar decisión: " + decision.name());
        resumenConfirmacion.setText(orden.detalle());
        correoConfirmacion.setText("Correo: pendiente de recibir el desafío de Core.");
        vigenciaConfirmacion.setText("Aún no se ha solicitado ni enviado un código MFA.");
        confirmacion.setVisible(true);
    }

    @FXML
    void cancelarConfirmacion() {
        tecladoController.limpiarCodigo();
        confirmacion.setVisible(false);
        resumenConfirmacion.setText("");
    }

    void guardarDescarga(DocumentoOrden documento, byte[] contenido) {
        boolean transferido = false;
        try {
            if (!activo || sesion == null || sesion.expirada() || guardado != null) {
                return;
            }
            FileChooser dialogo = new FileChooser();
            dialogo.setTitle("Guardar documento de respaldo");
            dialogo.setInitialFileName(documento.getNombre());
            File destino = dialogo.showSaveDialog(estado.getScene().getWindow());
            if (destino == null) {
                estado.setText("Descarga cancelada. No se guardó el documento.");
                return;
            }
            iniciarGuardado(destino, documento, contenido);
            transferido = true;
        } finally {
            if (!transferido) {
                Memoria.limpiar(contenido);
            }
        }
    }

    private void iniciarGuardado(File destino, DocumentoOrden documento, byte[] contenido) {
        guardado = new Task<Void>() {
            @Override
            protected Void call() throws IOException {
                GuardarRespaldo.guardar(destino.toPath(), documento, contenido);
                return null;
            }
        };
        guardado.setOnSucceeded(this::guardadoCompletado);
        guardado.setOnFailed(this::guardadoFallido);
        estado.setText("Guardando respaldo…");
        Thread hilo = new Thread(guardado, "securevault-descarga");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void guardadoCompletado(WorkerStateEvent evento) {
        guardado = null;
        if (activo) {
            estado.setText("Documento guardado. Puedes abrirlo con una aplicación de tu computadora.");
        }
    }

    private void guardadoFallido(WorkerStateEvent evento) {
        guardado = null;
        if (activo) {
            estado.setText("No se pudo guardar el documento. Revisa su integridad y el destino seleccionado.");
        }
    }

    public void limpiar() {
        activo = false;
        cancelarConfirmacion();
        tabla.getItems().clear();
        documentos.getItems().clear();
        detalle.clear();
        sesion = null;
    }
}
