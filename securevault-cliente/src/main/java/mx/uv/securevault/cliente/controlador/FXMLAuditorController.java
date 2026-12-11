package mx.uv.securevault.cliente.controlador;

import java.util.List;
import java.time.Instant;
import java.io.IOException;
import java.util.function.Consumer;
import javafx.beans.value.ObservableValue;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.util.Callback;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.auditoria.RegistroAuditoria;
import mx.uv.securevault.cliente.auditoria.ResultadoRegistro;
import mx.uv.securevault.cliente.auditoria.ServicioAuditoriaCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.cliente.util.ColumnasVista;

/**
 *
 * @author gaels
 */
public final class FXMLAuditorController {
    @FXML private TableView<RegistroAuditoria> tablaBitacora;
    @FXML private TableColumn<RegistroAuditoria, String> columnaId;
    @FXML private TableColumn<RegistroAuditoria, String> columnaFecha;
    @FXML private TableColumn<RegistroAuditoria, String> columnaUsuario;
    @FXML private TableColumn<RegistroAuditoria, String> columnaAccion;
    @FXML private TableColumn<RegistroAuditoria, String> columnaDetalle;
    @FXML private TableView<ResultadoRegistro> resultados;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoId;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoOrigen;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoFecha;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoEvento;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoEstado;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoMotivo;
    @FXML private Button verificar;
    @FXML private Button actualizarBitacora;
    @FXML private TextArea detalleSeleccionado;
    @FXML private Label estadoConsulta;
    @FXML private Label estadoIntegridad;
    @FXML private Label identidad;
    private Runnable cerrar;
    private String ultimaVerificacion = "";
    private SesionCliente sesion;
    private ServicioAuditoriaCliente servicio = new ServicioAuditoriaCliente();
    private Consumer<String> sesionInvalida = this::mostrarAviso;
    private Task<?> operacion;
    private boolean auditando;
    private boolean activo = true;

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        configurarSesion(sesion, cerrar, this::mostrarAviso);
    }

    public void configurarSesion(SesionCliente sesion, Runnable cerrar, Consumer<String> invalidar) {
        this.sesion = sesion;
        sesionInvalida = invalidar;
        this.cerrar = cerrar;
        identidad.setText(sesion.getUsuario() + " — " + sesion.getRol().getTitulo());
        estadoIntegridad.setText("Aún no se ha recibido una verificación de integridad.");
        actualizarBitacora();
    }

    void configurarServicio(ServicioAuditoriaCliente servicio) {
        this.servicio = servicio;
    }

    @FXML
    private void initialize() {
        tablaBitacora.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        resultados.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        ColumnasVista.texto(columnaId, RegistroAuditoria::getIdTexto);
        ColumnasVista.texto(columnaFecha, RegistroAuditoria::getFecha);
        ColumnasVista.texto(columnaUsuario, RegistroAuditoria::getUsuario);
        ColumnasVista.texto(columnaAccion, RegistroAuditoria::getEvento);
        ColumnasVista.texto(columnaDetalle, RegistroAuditoria::getDetalle);
        ColumnasVista.texto(resultadoId, ResultadoRegistro::getIdTexto);
        ColumnasVista.texto(resultadoOrigen, ResultadoRegistro::getOrigen);
        ColumnasVista.texto(resultadoFecha, ResultadoRegistro::getFecha);
        ColumnasVista.texto(resultadoEvento, ResultadoRegistro::getEvento);
        ColumnasVista.texto(resultadoEstado, ResultadoRegistro::getResultado);
        ColumnasVista.texto(resultadoMotivo, ResultadoRegistro::getMotivo);
        tablaBitacora.getSelectionModel().selectedItemProperty().addListener(this::seleccionarRegistro);
        resultados.getSelectionModel().selectedItemProperty().addListener(this::seleccionarResultado);
        resultados.setRowFactory(new Callback<TableView<ResultadoRegistro>, TableRow<ResultadoRegistro>>() {
            @Override
            public TableRow<ResultadoRegistro> call(TableView<ResultadoRegistro> tabla) {
                return crearFila();
            }
        });
        bloquear(false);
    }

    private TableRow<ResultadoRegistro> crearFila() {
        TableRow<ResultadoRegistro> fila = new TableRow<ResultadoRegistro>() {
            @Override
            protected void updateItem(ResultadoRegistro resultado, boolean vacio) {
                super.updateItem(resultado, vacio);
                getStyleClass().removeAll("integridad-correcta", "integridad-alterada");
                setAccessibleText("");
                if (!vacio && resultado != null) {
                    String estilo = "integridad-correcta";
                    if (!resultado.isCorrecto()) {
                        estilo = "integridad-alterada";
                    }
                    getStyleClass().add(estilo);
                    setAccessibleText(resultado.getResultado() + ": " + resultado.getMotivo());
                }
            }
        };
        return fila;
    }

    void mostrarRegistros(List<RegistroAuditoria> registros) {
        tablaBitacora.getSelectionModel().clearSelection();
        tablaBitacora.getItems().setAll(registros);
        tablaBitacora.setPlaceholder(new Label("No había eventos en el conjunto consultado."));
        estadoConsulta.setText("Registros recibidos: " + registros.size()
                + ". Consulta recibida (UTC): " + ColumnasVista.fecha(Instant.now()) + ".");
        resultados.getItems().clear();
        detalleSeleccionado.clear();
        ultimaVerificacion = "";
        estadoIntegridad.setStyle("");
        estadoIntegridad.setText("Aún no se ha recibido una verificación de integridad para esta consulta.");
    }

    void mostrarVerificacion(List<ResultadoRegistro> informe, Instant fecha) {
        int fallos = contarFallos(informe, fecha);
        String resumen = resumir(informe, fallos);
        ultimaVerificacion = resumen + " Resultado recibido (UTC): " + ColumnasVista.fecha(fecha) + ".";
        tablaBitacora.getSelectionModel().clearSelection();
        resultados.getSelectionModel().clearSelection();
        detalleSeleccionado.clear();
        resultados.getItems().setAll(informe);
        resultados.setPlaceholder(new Label("No había registros para verificar."));
        estadoIntegridad.setText(ultimaVerificacion);
        estadoIntegridad.setStyle("");
        if (!informe.isEmpty()) {
            estadoIntegridad.setStyle("-fx-text-fill: #256029;");
        }
        if (fallos > 0) {
            estadoIntegridad.setStyle("-fx-text-fill: #a51b1b; -fx-font-weight: bold;");
        }
    }

    private int contarFallos(List<ResultadoRegistro> informe, Instant fecha) {
        if (informe == null || fecha == null) {
            throw new IllegalArgumentException("La verificación está incompleta.");
        }
        int fallos = 0;
        for (ResultadoRegistro resultado : informe) {
            if (resultado == null) {
                throw new IllegalArgumentException("Falta un resultado de la verificación.");
            }
            if (!resultado.isCorrecto()) {
                fallos++;
            }
        }
        return fallos;
    }

    private String resumir(List<ResultadoRegistro> informe, int fallos) {
        String resumen = "No había registros ni órdenes para verificar.";
        if (!informe.isEmpty()) {
            int registros = 0;
            for (ResultadoRegistro resultado : informe) {
                if ("Bitácora".equals(resultado.getOrigen())) {
                    registros++;
                }
            }
            String estado = "Sin inconsistencias detectadas";
            if (fallos > 0) {
                estado = "Integridad comprometida";
            }
            resumen = estado + ". Examinados: " + informe.size() + ". Correctos: "
                    + (informe.size() - fallos) + ". Con fallos: " + fallos + ". Bitácora: "
                    + registros + ". Órdenes: " + (informe.size() - registros) + ".";
        }
        return resumen;
    }

    void mostrarFalloConsulta() {
        estadoConsulta.setText("No se pudo actualizar la bitácora. Los registros visibles pertenecen a la consulta anterior.");
    }

    void mostrarFalloVerificacion() {
        estadoIntegridad.setStyle("");
        estadoIntegridad.setText("No se pudo obtener una nueva verificación completa. "
                + "Los resultados visibles pertenecen a la revisión anterior.\n" + ultimaVerificacion);
    }

    public void limpiar() {
        activo = false;
        sesion = null;
        tablaBitacora.getItems().clear();
        resultados.getItems().clear();
        estadoConsulta.setText("");
        estadoIntegridad.setText("");
        ultimaVerificacion = "";
        detalleSeleccionado.clear();
        bloquear(false);
    }

    @FXML
    void actualizarBitacora() {
        if (!activo || sesion == null || estaOcupado()) {
            return;
        }
        final SesionCliente actual = sesion;
        Task<List<RegistroAuditoria>> tarea = new Task<List<RegistroAuditoria>>() {
            @Override
            protected List<RegistroAuditoria> call() throws IOException, OperacionException {
                return servicio.consultar(actual);
            }
        };
        auditando = false;
        estadoConsulta.setText("Consultando bitácora…");
        iniciar(tarea, this::mostrarRegistros);
    }

    @FXML
    void verificarIntegridad() {
        if (!activo || sesion == null || estaOcupado()) {
            return;
        }
        final SesionCliente actual = sesion;
        Task<List<ResultadoRegistro>> tarea = new Task<List<ResultadoRegistro>>() {
            @Override
            protected List<ResultadoRegistro> call() throws IOException, OperacionException {
                return servicio.ejecutar(actual);
            }
        };
        auditando = true;
        estadoIntegridad.setStyle("");
        estadoIntegridad.setText("Verificando integridad de la bitácora y de las órdenes…");
        iniciar(tarea, this::verificacionRecibida);
    }

    private void verificacionRecibida(List<ResultadoRegistro> informe) {
        mostrarVerificacion(informe, Instant.now());
    }

    private <T> void iniciar(Task<T> tarea, Consumer<T> recibir) {
        operacion = tarea;
        bloquear(true);
        tarea.setOnSucceeded(new EventHandler<WorkerStateEvent>() {
            @Override public void handle(WorkerStateEvent evento) {
                operacion = null;
                if (activo && sesion != null && !sesion.expirada()) {
                    recibir.accept(tarea.getValue());
                }
                bloquear(false);
            }
        });
        tarea.setOnFailed(this::operacionFallida);
        Thread hilo = new Thread(tarea, "securevault-auditoria");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void operacionFallida(WorkerStateEvent evento) {
        Throwable error = operacion.getException();
        operacion = null;
        if (!activo) {
            return;
        }
        Label etiqueta = estadoConsulta;
        if (auditando) {
            mostrarFalloVerificacion();
            etiqueta = estadoIntegridad;
        } else {
            mostrarFalloConsulta();
        }
        if (error instanceof OperacionException) {
            OperacionException problema = (OperacionException) error;
            etiqueta.setText(etiqueta.getText() + "\n" + problema.getMessage());
            if (problema.esSesionInvalida()) {
                sesionInvalida.accept(problema.getMessage());
            }
        } else {
            etiqueta.setText(etiqueta.getText() + "\nRevisa la conexión con el Proxy y vuelve a intentarlo.");
        }
        bloquear(false);
    }

    private void bloquear(boolean ocupado) {
        actualizarBitacora.setDisable(ocupado || !activo || sesion == null);
        verificar.setDisable(ocupado || !activo || sesion == null);
        tablaBitacora.setDisable(ocupado);
        resultados.setDisable(ocupado);
    }

    public boolean estaOcupado() {
        boolean ocupado = operacion != null;
        return ocupado;
    }

    public void mostrarAviso(String mensaje) {
        estadoConsulta.setText(mensaje);
    }

    @FXML
    private void cerrarSesion() {
        cerrar.run();
    }

    private void seleccionarRegistro(ObservableValue<? extends RegistroAuditoria> campo,
            RegistroAuditoria anterior, RegistroAuditoria actual) {
        if (actual != null) {
            resultados.getSelectionModel().clearSelection();
            detalleSeleccionado.setText(actual.detalleCompleto());
        } else if (resultados.getSelectionModel().getSelectedItem() == null) {
            detalleSeleccionado.clear();
        }
    }

    private void seleccionarResultado(ObservableValue<? extends ResultadoRegistro> campo,
            ResultadoRegistro anterior, ResultadoRegistro actual) {
        if (actual != null) {
            tablaBitacora.getSelectionModel().clearSelection();
            detalleSeleccionado.setText(actual.detalleCompleto());
        } else if (tablaBitacora.getSelectionModel().getSelectedItem() == null) {
            detalleSeleccionado.clear();
        }
    }
}
