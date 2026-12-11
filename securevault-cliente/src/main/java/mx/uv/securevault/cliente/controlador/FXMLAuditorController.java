package mx.uv.securevault.cliente.controlador;

import java.util.List;
import java.time.Instant;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.util.Callback;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.auditoria.RegistroAuditoria;
import mx.uv.securevault.cliente.auditoria.ResultadoRegistro;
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
    @FXML private TableColumn<ResultadoRegistro, String> resultadoFecha;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoEvento;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoEstado;
    @FXML private TableColumn<ResultadoRegistro, String> resultadoMotivo;
    @FXML private Button verificar;
    @FXML private Label estadoConsulta;
    @FXML private Label estadoIntegridad;
    @FXML private FXMLSesionController sesionController;
    private String ultimaVerificacion = "";

    public void configurarSesion(SesionCliente sesion, Runnable cerrar) {
        sesionController.configurar(sesion, cerrar);
        estadoConsulta.setText("La consulta de bitácora requiere integrar la operación de Core.");
        estadoIntegridad.setText("Aún no se ha recibido una verificación de integridad.");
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
        ColumnasVista.texto(resultadoFecha, ResultadoRegistro::getFecha);
        ColumnasVista.texto(resultadoEvento, ResultadoRegistro::getEvento);
        ColumnasVista.texto(resultadoEstado, ResultadoRegistro::getResultado);
        ColumnasVista.texto(resultadoMotivo, ResultadoRegistro::getMotivo);
        resultados.setRowFactory(new Callback<TableView<ResultadoRegistro>, TableRow<ResultadoRegistro>>() {
            @Override
            public TableRow<ResultadoRegistro> call(TableView<ResultadoRegistro> tabla) {
                return crearFila();
            }
        });
    }

    private TableRow<ResultadoRegistro> crearFila() {
        TableRow<ResultadoRegistro> fila = new TableRow<ResultadoRegistro>() {
            @Override
            protected void updateItem(ResultadoRegistro resultado, boolean vacio) {
                super.updateItem(resultado, vacio);
                setStyle("");
                setAccessibleText("");
                if (!vacio && resultado != null) {
                    String estilo = "-fx-background-color: #e8f5e9;";
                    if (!resultado.isCorrecto()) {
                        estilo = "-fx-background-color: #ffebee;";
                    }
                    setStyle(estilo);
                    setAccessibleText(resultado.getResultado() + ": " + resultado.getMotivo());
                }
            }
        };
        return fila;
    }

    void mostrarRegistros(List<RegistroAuditoria> registros) {
        tablaBitacora.getItems().setAll(registros);
        tablaBitacora.setPlaceholder(new Label("No había eventos en el conjunto consultado."));
        estadoConsulta.setText("Registros recibidos: " + registros.size() + ".");
        resultados.getItems().clear();
        ultimaVerificacion = "";
        estadoIntegridad.setStyle("");
        estadoIntegridad.setText("Aún no se ha recibido una verificación de integridad para esta consulta.");
    }

    void mostrarVerificacion(List<ResultadoRegistro> informe, Instant fecha) {
        int fallos = contarFallos(informe, fecha);
        String resumen = resumir(informe, fallos);
        ultimaVerificacion = resumen + " Verificación (UTC): " + ColumnasVista.fecha(fecha) + ".";
        resultados.getItems().setAll(informe);
        resultados.setPlaceholder(new Label("No había registros para verificar."));
        estadoIntegridad.setText(ultimaVerificacion);
        estadoIntegridad.setStyle("-fx-text-fill: #256029;");
        if (fallos > 0) {
            estadoIntegridad.setStyle("-fx-text-fill: #a51b1b; -fx-font-weight: bold;");
        }
    }

    private int contarFallos(List<ResultadoRegistro> informe, Instant fecha) {
        if (informe == null || fecha == null) {
            throw new IllegalArgumentException("La verificación está incompleta.");
        }
        long anterior = 0;
        int fallos = 0;
        for (ResultadoRegistro resultado : informe) {
            if (resultado == null || resultado.getId() <= anterior) {
                throw new IllegalArgumentException("Los resultados deben estar ordenados y sin repeticiones.");
            }
            anterior = resultado.getId();
            if (!resultado.isCorrecto()) {
                fallos++;
            }
        }
        return fallos;
    }

    private String resumir(List<ResultadoRegistro> informe, int fallos) {
        String resumen = "No había registros para verificar.";
        if (!informe.isEmpty()) {
            String estado = "Sin inconsistencias detectadas";
            if (fallos > 0) {
                estado = "Integridad comprometida";
            }
            resumen = estado + ". Examinados: " + informe.size() + ". Correctos: "
                    + (informe.size() - fallos) + ". Con fallos: " + fallos + ". IDs incluidos: "
                    + informe.get(0).getId() + " a " + informe.get(informe.size() - 1).getId() + ".";
        }
        return resumen;
    }

    void mostrarFalloConsulta() {
        estadoConsulta.setText("No se pudo actualizar la bitácora. Los registros visibles pertenecen a la consulta anterior.");
    }

    void mostrarFalloVerificacion() {
        estadoIntegridad.setText("No se pudo obtener una nueva verificación completa. "
                + "Los resultados visibles pertenecen a la revisión anterior.\n" + ultimaVerificacion);
    }

    public void limpiar() {
        tablaBitacora.getItems().clear();
        resultados.getItems().clear();
        estadoConsulta.setText("");
        estadoIntegridad.setText("");
        ultimaVerificacion = "";
    }
}
