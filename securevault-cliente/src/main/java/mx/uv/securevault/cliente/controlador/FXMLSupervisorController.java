package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import javafx.beans.value.ObservableValue;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.EventHandler;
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
import mx.uv.securevault.cliente.ordenes.DocumentoOrden;
import mx.uv.securevault.cliente.ordenes.OrdenSupervisor;
import mx.uv.securevault.cliente.ordenes.ServicioSupervisorCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.cliente.util.ColumnasVista;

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
    @FXML private TableColumn<OrdenSupervisor, String> columnaEstado;
    @FXML private Button actualizar;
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
    private Task<?> operacion;
    private boolean eligiendoDestino;
    private OrdenSupervisor ordenDetalle;
    private ServicioSupervisorCliente servicio = new ServicioSupervisorCliente();
    private Consumer<String> sesionInvalida = this::mostrarAviso;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        configurarSesion(sesion, cerrar, this::mostrarAviso);
    }

    public void configurarSesion(SesionCliente sesion, Runnable cerrar, Consumer<String> invalidar) {
        this.sesion = sesion;
        this.sesionInvalida = invalidar;
        sesionController.configurar(sesion, cerrar);
        actualizarOrdenes();
    }

    void configurarServicio(ServicioSupervisorCliente servicio) {
        this.servicio = servicio;
    }

    @FXML
    private void initialize() {
        ColumnasVista.texto(columnaId, OrdenSupervisor::getIdTexto);
        ColumnasVista.texto(columnaSolicitante, OrdenSupervisor::getSolicitante);
        ColumnasVista.texto(columnaBeneficiario, OrdenSupervisor::getBeneficiario);
        ColumnasVista.texto(columnaMonto, OrdenSupervisor::getMonto);
        ColumnasVista.texto(columnaFecha, OrdenSupervisor::getFechaTexto);
        ColumnasVista.texto(columnaEstado, OrdenSupervisor::getEstado);
        ColumnasVista.texto(columnaDocumento, DocumentoOrden::getNombre);
        ColumnasVista.texto(columnaTamanio, DocumentoOrden::getTamanioTexto);
        confirmacion.managedProperty().bind(confirmacion.visibleProperty());
        tabla.getSelectionModel().selectedItemProperty().addListener(this::mostrarDetalle);
        documentos.getSelectionModel().selectedItemProperty().addListener(this::seleccionarDocumento);
    }

    void mostrarOrdenes(List<OrdenSupervisor> ordenes) {
        cancelarConfirmacion();
        tabla.getSelectionModel().clearSelection();
        ordenDetalle = null;
        firmaSolicitante.setText("Firma del solicitante: sin comprobación recibida.");
        detalle.clear();
        documentos.getItems().clear();
        tabla.getItems().setAll(ordenes);
        tabla.setPlaceholder(new Label("No hay órdenes registradas."));
        estado.setText("Órdenes recibidas: " + ordenes.size() + ".");
    }

    private void mostrarDetalle(ObservableValue<? extends OrdenSupervisor> campo,
            OrdenSupervisor anterior, OrdenSupervisor actual) {
        cancelarConfirmacion();
        ordenDetalle = null;
        detalle.clear();
        documentos.getItems().clear();
        firmaSolicitante.setText("Firma del solicitante: sin comprobación recibida.");
        aprobar.setDisable(true);
        rechazar.setDisable(true);
        descargar.setDisable(true);
        if (actual != null && sesion != null && !estaOcupado()) {
            Task<OrdenSupervisor> tarea = new Task<OrdenSupervisor>() {
                @Override
                protected OrdenSupervisor call() throws IOException, OperacionException {
                    return servicio.detalle(sesion, actual.getId());
                }
            };
            estado.setText("Consultando detalle y comprobación de firma…");
            iniciar(tarea, this::detalleRecibido);
        }
    }

    @FXML
    void actualizarOrdenes() {
        if (!activo || sesion == null || estaOcupado()) {
            return;
        }
        mostrarOrdenes(java.util.Collections.emptyList());
        Task<List<OrdenSupervisor>> tarea = new Task<List<OrdenSupervisor>>() {
            @Override
            protected List<OrdenSupervisor> call() throws IOException, OperacionException {
                return servicio.listar(sesion);
            }
        };
        estado.setText("Consultando órdenes…");
        iniciar(tarea, this::mostrarOrdenes);
    }

    private void detalleRecibido(OrdenSupervisor orden) {
        OrdenSupervisor seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null || seleccionada.getId() != orden.getId()) {
            return;
        }
        ordenDetalle = orden;
        detalle.setText(orden.detalle());
        documentos.getItems().setAll(orden.getDocumentos());
        firmaSolicitante.setText("Firma del solicitante: " + orden.getEstadoFirma());
        estado.setText("Detalle de la orden consultado.");
    }

    private void seleccionarDocumento(ObservableValue<? extends DocumentoOrden> campo,
            DocumentoOrden anterior, DocumentoOrden actual) {
        descargar.setDisable(actual == null || ordenDetalle == null || estaOcupado());
    }

    @FXML
    void descargarSeleccionado() {
        DocumentoOrden documento = documentos.getSelectionModel().getSelectedItem();
        if (!activo || sesion == null || documento == null || ordenDetalle == null || estaOcupado()) {
            return;
        }
        File destino = elegirDestino(documento);
        if (destino == null) {
            estado.setText("Descarga cancelada. No se guardó el documento.");
            return;
        }
        final SesionCliente actual = sesion;
        Task<Void> tarea = new Task<Void>() {
            @Override
            protected Void call() throws IOException, OperacionException {
                byte[] contenido = servicio.descargar(actual, documento);
                documento.guardar(destino.toPath(), contenido);
                return null;
            }
        };
        estado.setText("Descargando y verificando documento…");
        iniciar(tarea, this::descargaCompletada);
    }

    private File elegirDestino(DocumentoOrden documento) {
        eligiendoDestino = true;
        try {
            FileChooser dialogo = new FileChooser();
            dialogo.setTitle("Guardar documento de respaldo");
            dialogo.setInitialFileName(documento.getNombre());
            File destino = dialogo.showSaveDialog(estado.getScene().getWindow());
            return destino;
        } finally {
            eligiendoDestino = false;
        }
    }

    private void descargaCompletada(Void resultado) {
        estado.setText("Documento guardado. Puedes abrirlo con una aplicación de tu computadora.");
    }

    private <T> void iniciar(Task<T> tarea, Consumer<T> recibir) {
        operacion = tarea;
        bloquear(true);
        tarea.setOnSucceeded(new EventHandler<WorkerStateEvent>() {
            @Override
            public void handle(WorkerStateEvent evento) {
                operacion = null;
                bloquear(false);
                if (activo && sesion != null && !sesion.expirada()) {
                    recibir.accept(tarea.getValue());
                }
            }
        });
        tarea.setOnFailed(this::operacionFallida);
        Thread hilo = new Thread(tarea, "securevault-consulta-supervisor");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void operacionFallida(WorkerStateEvent evento) {
        Throwable error = operacion.getException();
        operacion = null;
        bloquear(false);
        if (!activo) {
            return;
        }
        if (tabla.getItems().isEmpty()) {
            tabla.setPlaceholder(new Label("No se pudo consultar las órdenes."));
        }
        if (error instanceof OperacionException) {
            OperacionException problema = (OperacionException) error;
            estado.setText(problema.getMessage());
            if (problema.esSesionInvalida()) {
                sesionInvalida.accept(problema.getMessage());
            }
        } else {
            estado.setText("No se pudo completar la operación. Revisa la conexión, el documento y el destino seleccionado.");
        }
    }

    private void bloquear(boolean ocupado) {
        actualizar.setDisable(ocupado || !activo);
        tabla.setDisable(ocupado);
        documentos.setDisable(ocupado);
        descargar.setDisable(ocupado || ordenDetalle == null
                || documentos.getSelectionModel().getSelectedItem() == null || !activo);
    }

    public boolean estaOcupado() {
        boolean ocupado = operacion != null || eligiendoDestino;
        return ocupado;
    }

    public void mostrarAviso(String mensaje) {
        estado.setText(mensaje);
    }

    void prepararConfirmacion(OrdenSupervisor.TipoDecision decision) {
        OrdenSupervisor orden = ordenDetalle;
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

    public void limpiar() {
        activo = false;
        ordenDetalle = null;
        cancelarConfirmacion();
        tabla.getItems().clear();
        documentos.getItems().clear();
        detalle.clear();
        sesion = null;
    }
}
