package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.beans.value.ObservableValue;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.stage.FileChooser;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.ordenes.DatosOrden;
import mx.uv.securevault.cliente.ordenes.DocumentoRespaldo;
import mx.uv.securevault.cliente.ordenes.ServicioOrdenesCliente;
import mx.uv.securevault.cliente.ordenes.SolicitudOrden;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.cliente.vista.DialogosCliente.Firmador;
import mx.uv.securevault.cliente.vista.DialogosCliente;
import mx.uv.securevault.common.seguridad.Memoria;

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
    @FXML private Button editar;
    @FXML private FXMLSesionController sesionController;
    private final List<File> archivos = new ArrayList<>();
    private final List<String> nombres = new ArrayList<>();
    private ServicioOrdenesCliente servicio = new ServicioOrdenesCliente();
    private Firmador firmador = DialogosCliente::firmar;
    private SesionCliente sesion;
    private Consumer<String> sesionInvalida;
    private SolicitudOrden ordenRevisada;
    private Task<List<DocumentoRespaldo>> tarea;
    private Task<SolicitudOrden> preparacion;
    private Task<Integer> envio;
    private boolean firmando;
    private boolean incierto;
    private boolean activo = true;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        configurarSesion(sesion, cerrar, new Consumer<String>() {
            @Override
            public void accept(String mensaje) {
                sesion.close();
                cerrar.run();
            }
        });
    }

    public void configurarSesion(SesionCliente sesion, Runnable cerrar, Consumer<String> sesionInvalida) {
        this.sesion = sesion;
        this.sesionInvalida = sesionInvalida;
        sesionController.configurar(sesion, cerrar);
        estado.setText("Completa los datos, revisa la orden y confirma su firma y envío.");
        actualizarControles();
    }

    void configurarRegistro(ServicioOrdenesCliente servicio, Firmador firmador) {
        this.servicio = servicio;
        this.firmador = firmador;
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
        if (!estaOcupado() && !incierto) {
            limpiarRevision();
            actualizarControles();
        }
    }

    private void alSalirDelMonto(ObservableValue<? extends Boolean> campo, Boolean anterior, Boolean actual) {
        if (!actual && !monto.getText().isEmpty() && !incierto) {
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
        actualizarControles();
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
        if (estaOcupado() || !activo || incierto || elegidos == null || elegidos.isEmpty()) {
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
        if (indice >= 0 && !estaOcupado() && !incierto) {
            archivos.remove(indice);
            nombres.remove(indice);
            respaldos.getItems().setAll(nombres);
            actualizarContador();
            limpiarRevision();
            actualizarControles();
        }
    }

    @FXML
    private void revisarOrden() {
        if (estaOcupado() || incierto) {
            return;
        }
        if (!sesionValida()) {
            estado.setText("Inicia sesión como Operador para revisar la orden.");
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
        actualizarControles();
        estado.setText("Validando datos y documentos…");
        iniciarHilo(tarea, "securevault-revision-orden");
    }

    private void revisionCompletada(List<File> nuevos, DatosOrden datos) {
        List<DocumentoRespaldo> documentos = tarea.getValue();
        tarea = null;
        if (!activo) {
            return;
        }
        archivos.clear();
        archivos.addAll(nuevos);
        nombres.clear();
        for (DocumentoRespaldo documento : documentos) {
            nombres.add(documento.toString());
        }
        respaldos.getItems().setAll(nombres);
        actualizarContador();
        if (datos != null && sesionValida()) {
            ordenRevisada = new SolicitudOrden(sesion.getIdUsuario(), datos, documentos);
            resumen.setText(ordenRevisada.resumen());
            estado.setText("Revisa el resumen. Puedes confirmar la firma y el envío de la orden.");
        } else {
            estado.setText("Respaldos agregados. Completa los datos y revisa la orden.");
        }
        actualizarControles();
    }

    private void revisionFallida(WorkerStateEvent evento) {
        Throwable error = tarea.getException();
        tarea = null;
        if (!activo) {
            return;
        }
        actualizarControles();
        if (error instanceof IllegalArgumentException) {
            estado.setText(error.getMessage());
        } else {
            estado.setText("Revisa los respaldos: deben ser accesibles, PDF/JPG/JPEG/PNG y de hasta 1 MiB. "
                    + "La selección anterior se conserva.");
        }
    }

    @FXML
    private void firmarYEnviar() {
        if (estaOcupado() || !activo) {
            return;
        }
        if (!sesionValida()) {
            sesionInvalida.accept("La sesión ya no es válida. Inicia sesión nuevamente.");
            return;
        }
        if (ordenRevisada != null && ordenRevisada.estaFirmada()) {
            iniciarEnvio();
            return;
        }
        if (ordenRevisada == null) {
            return;
        }
        final SolicitudOrden revisada = ordenRevisada;
        preparacion = new Task<SolicitudOrden>() {
            @Override
            protected SolicitudOrden call() throws IOException {
                revisada.prepararFirma();
                return revisada;
            }
        };
        preparacion.setOnSucceeded(this::preparacionCompletada);
        preparacion.setOnFailed(this::preparacionFallida);
        actualizarControles();
        estado.setText("Comprobando los documentos antes de firmar…");
        iniciarHilo(preparacion, "securevault-preparar-firma");
    }

    private void preparacionCompletada(WorkerStateEvent evento) {
        SolicitudOrden recibida = preparacion.getValue();
        preparacion = null;
        if (!activo) {
            recibida.close();
            return;
        }
        ordenRevisada = recibida;
        if (!sesionValida()) {
            sesionInvalida.accept("La sesión expiró. Inicia sesión nuevamente.");
            return;
        }
        solicitarFirma();
    }

    private void preparacionFallida(WorkerStateEvent evento) {
        preparacion = null;
        if (activo) {
            limpiarRevision();
            actualizarControles();
            estado.setText("Un respaldo no está disponible o cambió desde la revisión. Revisa nuevamente la orden.");
        }
    }

    private void solicitarFirma() {
        firmando = true;
        actualizarControles();
        boolean firmada = false;
        try {
            firmada = firmarSolicitud();
        } catch (IOException | RuntimeException ex) {
            estado.setText("No se pudo completar la firma. Revisa el archivo de llaves del usuario.");
        } finally {
            firmando = false;
        }
        if (!firmada) {
            descartarFirma();
        }
        actualizarControles();
        if (activo && !sesionValida()) {
            sesionInvalida.accept("La sesión expiró. Inicia sesión nuevamente.");
        } else if (activo && firmada) {
            iniciarEnvio();
        }
    }

    private boolean firmarSolicitud() throws IOException {
        byte[] datos = ordenRevisada.datosParaFirma();
        byte[] firma = null;
        boolean firmada = false;
        try {
            Optional<byte[]> resultado = firmador.firmar(estado.getScene().getWindow(), sesion.getUsuario(), datos);
            if (resultado.isPresent()) {
                firma = resultado.get();
                if (activo && sesionValida()) {
                    ordenRevisada.establecerFirma(firma);
                    firmada = true;
                }
            } else {
                estado.setText("Firma cancelada. Los datos de la orden se conservan.");
            }
            return firmada;
        } finally {
            Memoria.limpiar(datos);
            Memoria.limpiar(firma);
        }
    }

    private void iniciarEnvio() {
        final SolicitudOrden solicitud = ordenRevisada;
        final SesionCliente actual = sesion;
        envio = new Task<Integer>() {
            @Override
            protected Integer call() throws IOException, OperacionException {
                int idOrden = servicio.registrar(actual, solicitud);
                return idOrden;
            }
        };
        envio.setOnSucceeded(this::envioCompletado);
        envio.setOnFailed(this::envioFallido);
        actualizarControles();
        estado.setText("Enviando la orden firmada…");
        iniciarHilo(envio, "securevault-registrar-orden");
    }

    private void envioCompletado(WorkerStateEvent evento) {
        int idOrden = envio.getValue();
        envio = null;
        if (!activo) {
            descartarFirma();
            return;
        }
        limpiarRevision();
        monto.clear();
        beneficiario.clear();
        descripcion.clear();
        archivos.clear();
        nombres.clear();
        respaldos.getItems().clear();
        actualizarContador();
        actualizarControles();
        estado.setText("Orden registrada correctamente. Número de orden: " + idOrden + ". Estado: PENDIENTE.");
    }

    private void envioFallido(WorkerStateEvent evento) {
        Throwable fallo = envio.getException();
        envio = null;
        if (!activo) {
            descartarFirma();
            return;
        }
        if (fallo instanceof OperacionException) {
            OperacionException error = (OperacionException) fallo;
            if (error.esSesionInvalida()) {
                String mensaje = error.getMessage();
                if (incierto) {
                    mensaje += " El resultado del registro anterior sigue sin confirmar.";
                }
                sesionInvalida.accept(mensaje);
                return;
            }
            if (error.requiereCorreccion()) {
                limpiarRevision();
                actualizarControles();
                estado.setText(error.getMessage() + " Revisa la orden y vuelve a firmarla.");
                return;
            }
        }
        incierto = true;
        actualizarControles();
        estado.setText("No se pudo confirmar el registro. Reintenta el envío de esta misma solicitud; "
                + "se conservan su firma y documentos.");
    }

    @FXML
    private void editarRevision() {
        if (estaOcupado()) {
            return;
        }
        if (incierto && !confirmarDescarte()) {
            return;
        }
        limpiarRevision();
        actualizarControles();
        estado.setText("Puedes editar los datos. Será necesario revisar y firmar nuevamente.");
    }

    private boolean confirmarDescarte() {
        ButtonType conservar = new ButtonType("Conservar solicitud", ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType descartar = new ButtonType("Descartar revisión", ButtonBar.ButtonData.OK_DONE);
        Alert aviso = new Alert(Alert.AlertType.CONFIRMATION,
                "La orden podría haberse registrado. Reintenta el envío para conocer su resultado. "
                + "Si descartas y envías una nueva solicitud, podrías registrar otra orden.", conservar, descartar);
        aviso.initOwner(estado.getScene().getWindow());
        aviso.setHeaderText("El resultado del registro todavía no está confirmado");
        Optional<ButtonType> respuesta = aviso.showAndWait();
        boolean aceptado = respuesta.isPresent() && respuesta.get() == descartar;
        return aceptado;
    }

    private boolean sesionValida() {
        boolean valida = sesion != null && !sesion.expirada() && sesion.getRol() == RolCliente.OPERADOR;
        return valida;
    }

    public boolean estaOcupado() {
        boolean ocupado = tarea != null || preparacion != null || envio != null || firmando;
        return ocupado;
    }

    public boolean tieneRegistroSinConfirmar() {
        return incierto;
    }

    public boolean confirmarCierre() {
        boolean cerrar = true;
        if (incierto) {
            cerrar = confirmarDescarte();
        }
        return cerrar;
    }

    public void mostrarAviso(String mensaje) {
        estado.setText(mensaje);
    }

    private void actualizarControles() {
        boolean ocupado = estaOcupado();
        boolean capturando = !ocupado && !incierto;
        monto.setDisable(!capturando);
        beneficiario.setDisable(!capturando);
        descripcion.setDisable(!capturando);
        respaldos.setDisable(!capturando);
        seleccionar.setDisable(!capturando || archivos.size() >= 5);
        revisar.setDisable(!capturando);
        quitar.setDisable(!capturando || respaldos.getSelectionModel().getSelectedIndex() < 0);
        agregarPendiente.setDisable(ocupado || ordenRevisada == null || !sesionValida());
        editar.setDisable(ocupado || ordenRevisada == null);
        agregarPendiente.setText("Firmar y enviar orden");
        if (incierto) {
            agregarPendiente.setText("Reintentar envío");
        }
    }

    private void actualizarContador() {
        nombreRespaldo.setText(archivos.size() + " de 5 documentos. Máximo 1 MiB por archivo.");
    }

    private void descartarFirma() {
        if (ordenRevisada != null) {
            ordenRevisada.descartarFirma();
        }
    }

    private void limpiarRevision() {
        if (ordenRevisada != null) {
            ordenRevisada.close();
        }
        incierto = false;
        ordenRevisada = null;
        estado.setText("");
        resumen.clear();
    }

    private void iniciarHilo(Task<?> trabajo, String nombre) {
        Thread hilo = new Thread(trabajo, nombre);
        hilo.setDaemon(true);
        hilo.start();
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
