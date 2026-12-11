package mx.uv.securevault.cliente.controlador;

import java.util.Arrays;
import java.util.function.Consumer;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.concurrent.Task;
import javafx.concurrent.WorkerStateEvent;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import mx.uv.securevault.cliente.acceso.IntentoMfa;
import mx.uv.securevault.cliente.acceso.ServicioAccesoCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.seguridad.EntradaSecreta;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.cliente.SecurevaultCliente;
import mx.uv.securevault.common.red.RespuestaRed;

/**
 *
 * @author gaels
 */
public final class FXMLLoginController {
    @FXML private TextField usuario;
    @FXML private TextField campoContrasenia;
    @FXML private Label etiquetaUsuario;
    @FXML private Label etiquetaContrasenia;
    @FXML private Label estado;
    @FXML private Label correo;
    @FXML private Label vigencia;
    @FXML private VBox credenciales;
    @FXML private VBox formularioMfa;
    @FXML private Button conexion;
    @FXML private FXMLTecladoMfaController tecladoController;

    private final EntradaSecreta contrasenia = new EntradaSecreta(128);
    private final Timeline reloj = new Timeline(new KeyFrame(Duration.seconds(1), this::actualizarVigencia));
    private ServicioAccesoCliente servicio;
    private Consumer<SesionCliente> abrirPerfil;
    private IntentoMfa intento;
    private boolean ocupado;
    private Task<IntentoMfa> tareaInicio;
    private Task<SesionCliente> tareaVerificacion;
    private Task<RespuestaRed> tareaConexion;

    public void configurar(ServicioAccesoCliente servicio, Consumer<SesionCliente> abrirPerfil) {
        this.servicio = servicio;
        this.abrirPerfil = abrirPerfil;
    }

    @FXML
    private void initialize() {
        etiquetaUsuario.setLabelFor(usuario);
        etiquetaContrasenia.setLabelFor(campoContrasenia);
        usuario.setTextFormatter(new TextFormatter<String>(this::limitarUsuario));
        campoContrasenia.addEventFilter(KeyEvent.KEY_TYPED, this::capturarContrasenia);
        campoContrasenia.addEventFilter(KeyEvent.KEY_PRESSED, this::borrarCaracter);
        credenciales.managedProperty().bind(credenciales.visibleProperty());
        formularioMfa.managedProperty().bind(formularioMfa.visibleProperty());
        reloj.setCycleCount(Timeline.INDEFINITE);
    }

    private TextFormatter.Change limitarUsuario(TextFormatter.Change cambio) {
        if (cambio.getControlNewText().length() > 30) {
            return null;
        }
        return cambio;
    }

    private void borrarCaracter(KeyEvent evento) {
        if (evento.getCode() == KeyCode.BACK_SPACE || evento.getCode() == KeyCode.DELETE) {
            if (!ocupado) {
                contrasenia.borrarUltimo();
                campoContrasenia.setText(contrasenia.mascara());
            }
            evento.consume();
        }
    }

    private void capturarContrasenia(KeyEvent evento) {
        if (!ocupado && !evento.isControlDown() && !evento.isMetaDown()) {
            String entrada = evento.getCharacter();
            for (int i = 0; i < entrada.length(); i++) {
                if (!Character.isISOControl(entrada.charAt(i))) {
                    contrasenia.agregar(entrada.charAt(i));
                }
            }
            campoContrasenia.setText(contrasenia.mascara());
        }
        evento.consume();
    }

    @FXML
    private void ingresar() {
        if (ocupado || intento != null) {
            return;
        }
        final String nombre = usuario.getText().trim();
        final char[] clave = contrasenia.consumir();
        campoContrasenia.clear();
        tareaInicio = new Task<IntentoMfa>() {
            @Override
            protected IntentoMfa call() throws Exception {
                try {
                    return servicio.iniciar(nombre, clave);
                } finally {
                    Arrays.fill(clave, '\0');
                }
            }
        };
        tareaInicio.setOnSucceeded(this::inicioCompletado);
        ejecutar(tareaInicio, "Validando credenciales…");
    }

    private void inicioCompletado(WorkerStateEvent evento) {
        intento = tareaInicio.getValue();
        tareaInicio = null;
        credenciales.setVisible(false);
        formularioMfa.setVisible(true);
        correo.setText("Revisa el código enviado a " + intento.getCorreoOculto());
        mostrarError("");
        cambiarOcupado(false);
        actualizarVigencia(null);
        if (intento != null) {
            reloj.playFromStart();
        }
    }

    @FXML
    private void verificar() {
        if (ocupado || intento == null) {
            return;
        }
        final IntentoMfa actual = intento;
        final char[] codigo = tecladoController.consumir();
        if (codigo.length != 6) {
            Arrays.fill(codigo, '\0');
            mostrarError("Ingresa los seis dígitos del código.");
            return;
        }
        tareaVerificacion = new Task<SesionCliente>() {
            @Override
            protected SesionCliente call() throws Exception {
                try {
                    return servicio.verificar(actual, codigo);
                } finally {
                    Arrays.fill(codigo, '\0');
                }
            }
        };
        tareaVerificacion.setOnSucceeded(this::verificacionCompletada);
        ejecutar(tareaVerificacion, "Verificando código…");
    }

    private void verificacionCompletada(WorkerStateEvent evento) {
        SesionCliente sesion = tareaVerificacion.getValue();
        tareaVerificacion = null;
        cambiarOcupado(false);
        limpiarSecretos();
        usuario.clear();
        abrirPerfil.accept(sesion);
    }

    private void ejecutar(Task<?> tarea, String mensaje) {
        cambiarOcupado(true);
        mostrarError(mensaje);
        tarea.setOnFailed(this::operacionFallida);
        Thread hilo = new Thread(tarea, "securevault-acceso");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void operacionFallida(WorkerStateEvent evento) {
        Task<?> tarea = (Task<?>) evento.getSource();
        Throwable fallo = tarea.getException();
        boolean conexionFallida = tarea == tareaConexion;
        tareaConexion = null;
        tareaInicio = null;
        tareaVerificacion = null;
        cambiarOcupado(false);
        if (conexionFallida) {
            mostrarError("No se pudo completar la conexión con el Proxy.");
            return;
        }
        if (fallo instanceof OperacionException) {
            OperacionException error = (OperacionException) fallo;
            if ("CODIGO_INVALIDO".equals(error.getCodigo()) && intento != null) {
                mostrarError(error.getMessage());
                actualizarVigencia(null);
                return;
            }
            limpiarSecretos();
            mostrarError(error.getMessage());
        } else {
            limpiarSecretos();
            mostrarError("No se pudo completar el acceso. Revisa la llave pública, el Proxy y el servidor.");
        }
    }

    private void actualizarVigencia(ActionEvent evento) {
        if (intento == null) {
            return;
        }
        long segundos = intento.segundosRestantes();
        vigencia.setText("Vigencia restante: " + segundos + " segundos");
        if (segundos == 0 && !ocupado) {
            limpiarSecretos();
            mostrarError("El código expiró. Inicia sesión nuevamente.");
        }
    }

    private void cambiarOcupado(boolean valor) {
        ocupado = valor;
        credenciales.setDisable(valor);
        formularioMfa.setDisable(valor);
        conexion.setDisable(valor || intento != null);
    }

    public boolean estaOcupado() {
        return ocupado;
    }

    @FXML
    private void cancelar() {
        if (!ocupado) {
            limpiarSecretos();
            mostrarError("");
        }
    }

    @FXML
    private void probarConexion() {
        if (!ocupado && intento == null) {
            tareaConexion = new Task<RespuestaRed>() {
                @Override
                protected RespuestaRed call() throws java.io.IOException {
                    return servicio.probarConexion();
                }
            };
            tareaConexion.setOnSucceeded(this::conexionCompletada);
            ejecutar(tareaConexion, "Probando conexión…");
        }
    }

    private void conexionCompletada(WorkerStateEvent evento) {
        mostrarError(SecurevaultCliente.mensajeDe(tareaConexion.getValue()));
        tareaConexion = null;
        cambiarOcupado(false);
    }

    public void mostrarError(String mensaje) {
        estado.setText(mensaje);
    }

    public void limpiarSecretos() {
        reloj.stop();
        contrasenia.limpiar();
        campoContrasenia.clear();
        tecladoController.limpiarCodigo();
        if (intento != null) {
            intento.close();
            intento = null;
        }
        correo.setText("");
        vigencia.setText("");
        formularioMfa.setVisible(false);
        credenciales.setVisible(true);
        cambiarOcupado(false);
    }
}
