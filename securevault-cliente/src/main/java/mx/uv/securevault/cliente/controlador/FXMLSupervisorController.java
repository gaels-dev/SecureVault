package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.event.ActionEvent;
import javafx.util.Duration;
import mx.uv.securevault.cliente.acceso.IntentoMfa;
import mx.uv.securevault.cliente.vista.DialogosCliente;
import mx.uv.securevault.common.seguridad.Memoria;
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
    @FXML private Button reenviarCodigo;
    @FXML private Button firmarDecision;
    @FXML private VBox confirmacion;
    @FXML private Label tituloConfirmacion;
    @FXML private Label resumenConfirmacion;
    @FXML private Label correoConfirmacion;
    @FXML private Label vigenciaConfirmacion;
    @FXML private Label firmaSolicitante;
    @FXML private Label estado;
    @FXML private FXMLTecladoMfaController tecladoController;
    @FXML private Label identidad;
    private Runnable cerrar;
    private SesionCliente sesion;
    private boolean activo = true;
    private Task<?> operacion;
    private boolean dialogoAbierto;
    private OrdenSupervisor ordenDetalle;
    private OrdenSupervisor.TipoDecision decision;
    private IntentoMfa intento;
    private boolean resolviendo;
    private DialogosCliente.Firmador firmador = DialogosCliente::firmar;
    private final Timeline reloj = new Timeline(new KeyFrame(Duration.seconds(1), this::actualizarVigencia));
    private ServicioSupervisorCliente servicio = new ServicioSupervisorCliente();
    private Consumer<String> sesionInvalida = this::mostrarAviso;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        configurarSesion(sesion, cerrar, this::mostrarAviso);
    }

    public void configurarSesion(SesionCliente sesion, Runnable cerrar, Consumer<String> invalidar) {
        this.sesion = sesion;
        this.sesionInvalida = invalidar;
        this.cerrar = cerrar;
        identidad.setText(sesion.getUsuario() + " — " + sesion.getRol().getTitulo());
        actualizarOrdenes();
    }

    void configurarServicio(ServicioSupervisorCliente servicio) {
        this.servicio = servicio;
    }

    void configurarFirma(DialogosCliente.Firmador firmador) {
        this.firmador = firmador;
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
        reloj.setCycleCount(Timeline.INDEFINITE);
        confirmacion.managedProperty().bind(confirmacion.visibleProperty());
        tabla.getSelectionModel().selectedItemProperty().addListener(this::mostrarDetalle);
        documentos.getSelectionModel().selectedItemProperty().addListener(this::seleccionarDocumento);
    }

    void mostrarOrdenes(List<OrdenSupervisor> ordenes) {
        limpiarConfirmacion();
        tabla.getSelectionModel().clearSelection();
        descartarDetalle();
        tabla.getItems().setAll(ordenes);
        tabla.setPlaceholder(new Label("No hay órdenes registradas."));
        estado.setText("Órdenes recibidas: " + ordenes.size() + ".");
    }

    private void mostrarDetalle(ObservableValue<? extends OrdenSupervisor> campo,
            OrdenSupervisor anterior, OrdenSupervisor actual) {
        limpiarConfirmacion();
        descartarDetalle();
        bloquear(estaOcupado());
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
        if (sesion.getIdUsuario() == orden.getSolicitanteId()) {
            estado.setText("No puedes aprobar ni rechazar una orden propia.");
        }
        bloquear(false);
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
        dialogoAbierto = true;
        try {
            FileChooser dialogo = new FileChooser();
            dialogo.setTitle("Guardar documento de respaldo");
            dialogo.setInitialFileName(documento.getNombre());
            File destino = dialogo.showSaveDialog(estado.getScene().getWindow());
            return destino;
        } finally {
            dialogoAbierto = false;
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
                } else if (tarea.getValue() instanceof IntentoMfa) {
                    ((IntentoMfa) tarea.getValue()).close();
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
        if (!activo) {
            return;
        }
        if (resolviendo) {
            resolviendo = false;
            falloResolucion(error);
        } else {
            mostrarFallo(error);
        }
        bloquear(false);
    }

    private void mostrarFallo(Throwable error) {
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

    private void falloResolucion(Throwable error) {
        if (error instanceof OperacionException) {
            String codigo = ((OperacionException) error).getCodigo();
            if ("CODIGO_INVALIDO".equals(codigo)) {
                mostrarFallo(error);
                return;
            }
            if ("CODIGO_EXPIRADO".equals(codigo)) {
                caducarCodigo();
                mostrarFallo(error);
                return;
            }
        }
        limpiarConfirmacion();
        descartarDetalle();
        mostrarFallo(error);
        if (activo && sesion != null && !sesion.expirada()) {
            estado.setText(estado.getText() + " Actualiza las órdenes para consultar el resultado antes de intentarlo de nuevo.");
        }
    }

    private void bloquear(boolean ocupado) {
        boolean confirmando = confirmacion.isVisible();
        actualizar.setDisable(ocupado || confirmando || !activo);
        tabla.setDisable(ocupado || confirmando);
        documentos.setDisable(ocupado || confirmando);
        descargar.setDisable(ocupado || confirmando || ordenDetalle == null
                || documentos.getSelectionModel().getSelectedItem() == null || !activo);
        aprobar.setDisable(ocupado || confirmando || !puedeResolver());
        rechazar.setDisable(ocupado || confirmando || !puedeResolver());
        confirmacion.setDisable(ocupado);
        reenviarCodigo.setDisable(ocupado || !puedeResolver());
        firmarDecision.setDisable(ocupado || intento == null || intento.segundosRestantes() == 0 || !puedeResolver());
        firmarDecision.setText("Desbloquear llave y firmar decisión");
        if (ordenDetalle != null && ordenDetalle.tieneFirmaDecision()) {
            firmarDecision.setText("Confirmar decisión");
        }
    }

    private boolean puedeResolver() {
        boolean permitido = activo && sesion != null && !sesion.expirada()
                && sesion.getRol() == RolCliente.SUPERVISOR && ordenDetalle != null
                && ordenDetalle.getSolicitanteId() > 0 && ordenDetalle.getSolicitanteId() != sesion.getIdUsuario()
                && ordenDetalle.getHashFirma() != null && "PENDIENTE".equals(ordenDetalle.getEstado());
        return permitido;
    }

    public boolean estaOcupado() {
        boolean ocupado = operacion != null || dialogoAbierto;
        return ocupado;
    }

    public void mostrarAviso(String mensaje) {
        estado.setText(mensaje);
    }

    @FXML
    private void cerrarSesion() {
        cerrar.run();
    }

    @FXML
    private void aprobarOrden() {
        prepararConfirmacion(OrdenSupervisor.TipoDecision.APROBADA);
    }

    @FXML
    private void rechazarOrden() {
        prepararConfirmacion(OrdenSupervisor.TipoDecision.RECHAZADA);
    }

    void prepararConfirmacion(OrdenSupervisor.TipoDecision decision) {
        if (estaOcupado() || !puedeResolver() || decision == null) {
            estado.setText("La orden requiere sesión válida, firma verificada y un Supervisor distinto del solicitante.");
            return;
        }
        limpiarConfirmacion();
        this.decision = decision;
        tituloConfirmacion.setText("Confirmar decisión: " + decision.name());
        resumenConfirmacion.setText(ordenDetalle.detalle());
        confirmacion.setVisible(true);
        solicitarCodigo();
    }

    @FXML
    private void solicitarCodigo() {
        if (estaOcupado() || !puedeResolver() || decision == null) {
            return;
        }
        caducarCodigo();
        final SesionCliente actual = sesion;
        final OrdenSupervisor orden = ordenDetalle;
        final OrdenSupervisor.TipoDecision tipo = decision;
        Task<IntentoMfa> tarea = new Task<IntentoMfa>() {
            @Override
            protected IntentoMfa call() throws IOException, OperacionException {
                return servicio.solicitarMfa(actual, orden, tipo);
            }
        };
        correoConfirmacion.setText("Solicitando el envío del código al correo registrado…");
        estado.setText("Solicitando código de confirmación…");
        iniciar(tarea, this::codigoRecibido);
    }

    private void codigoRecibido(IntentoMfa recibido) {
        intento = recibido;
        correoConfirmacion.setText("Revisa el código enviado a " + intento.getCorreoOculto());
        estado.setText("Ingresa el código con el teclado numérico y confirma la firma de tu decisión.");
        actualizarVigencia(null);
        if (intento != null) {
            reloj.playFromStart();
        }
        bloquear(false);
    }

    private void actualizarVigencia(ActionEvent evento) {
        if (intento != null) {
            long segundos = intento.segundosRestantes();
            vigenciaConfirmacion.setText("Vigencia restante: " + segundos + " segundos");
            if (segundos == 0 && !estaOcupado()) {
                caducarCodigo();
                estado.setText("El código expiró. Solicita uno nuevo.");
                bloquear(false);
            }
        }
    }

    private void caducarCodigo() {
        reloj.stop();
        if (intento != null) {
            intento.close();
            intento = null;
        }
        if (ordenDetalle != null) {
            ordenDetalle.limpiarDecision();
        }
        tecladoController.limpiarCodigo();
        vigenciaConfirmacion.setText("Solicita un nuevo código para confirmar.");
    }

    @FXML
    private void firmarDecision() {
        if (estaOcupado() || !puedeResolver() || intento == null) {
            return;
        }
        if (intento.segundosRestantes() == 0) {
            actualizarVigencia(null);
            return;
        }
        char[] codigo = tecladoController.consumir();
        try {
            if (codigo.length != 6) {
                estado.setText("Ingresa los seis dígitos del código.");
                return;
            }
            if (!ordenDetalle.tieneFirmaDecision() && !firmarOrden()) {
                return;
            }
            if (sesion.expirada() || intento.segundosRestantes() == 0) {
                caducarCodigo();
                estado.setText("La sesión o el código expiraron. Vuelve a solicitar la confirmación.");
                return;
            }
            iniciarResolucion(codigo);
            codigo = null;
        } catch (IOException | RuntimeException ex) {
            if (ordenDetalle != null) {
                ordenDetalle.limpiarDecision();
            }
            estado.setText("No se pudo completar la firma. Revisa el archivo de llaves del usuario.");
        } finally {
            Memoria.limpiar(codigo);
            bloquear(estaOcupado());
        }
    }

    private boolean firmarOrden() throws IOException {
        byte[] datos = ordenDetalle.prepararDecision(decision, sesion.getIdUsuario());
        byte[] firma = null;
        dialogoAbierto = true;
        bloquear(true);
        try {
            Optional<byte[]> resultado = firmador.firmar(estado.getScene().getWindow(), sesion.getUsuario(), datos);
            if (!resultado.isPresent()) {
                ordenDetalle.limpiarDecision();
                estado.setText("Firma cancelada. La orden no fue enviada para su resolución.");
                return false;
            }
            firma = resultado.get();
            ordenDetalle.establecerFirmaDecision(firma);
            return true;
        } finally {
            Memoria.limpiar(datos);
            Memoria.limpiar(firma);
            dialogoAbierto = false;
        }
    }

    private void iniciarResolucion(final char[] codigo) {
        final SesionCliente actual = sesion;
        final OrdenSupervisor orden = ordenDetalle;
        final IntentoMfa desafio = intento;
        Task<String> tarea = new Task<String>() {
            @Override
            protected String call() throws IOException, OperacionException {
                return servicio.resolver(actual, orden, desafio, codigo);
            }
        };
        resolviendo = true;
        estado.setText("Enviando la decisión firmada…");
        iniciar(tarea, this::resolucionCompletada);
    }

    private void resolucionCompletada(String nuevoEstado) {
        resolviendo = false;
        limpiarConfirmacion();
        ordenDetalle.establecerEstado(nuevoEstado);
        OrdenSupervisor fila = tabla.getSelectionModel().getSelectedItem();
        if (fila != null && fila.getId() == ordenDetalle.getId()) {
            fila.establecerEstado(nuevoEstado);
            tabla.refresh();
        }
        detalle.setText(ordenDetalle.detalle());
        estado.setText("Orden " + ordenDetalle.getId() + " confirmada: " + nuevoEstado + ".");
        bloquear(false);
    }

    @FXML
    void cancelarConfirmacion() {
        if (!estaOcupado()) {
            limpiarConfirmacion();
            estado.setText("Confirmación cancelada.");
            bloquear(false);
        }
    }

    private void limpiarConfirmacion() {
        caducarCodigo();
        decision = null;
        confirmacion.setVisible(false);
        resumenConfirmacion.setText("");
        correoConfirmacion.setText("");
        vigenciaConfirmacion.setText("");
    }

    private void descartarDetalle() {
        if (ordenDetalle != null) {
            ordenDetalle.limpiarDecision();
        }
        ordenDetalle = null;
        detalle.clear();
        documentos.getItems().clear();
        firmaSolicitante.setText("Firma del solicitante: sin comprobación recibida.");
    }

    public void limpiar() {
        activo = false;
        limpiarConfirmacion();
        descartarDetalle();
        tabla.getItems().clear();
        sesion = null;
    }
}
