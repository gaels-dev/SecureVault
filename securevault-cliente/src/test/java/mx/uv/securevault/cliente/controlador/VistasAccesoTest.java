package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Optional;
import javafx.stage.Window;
import mx.uv.securevault.cliente.vista.DialogosCliente;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.auditoria.RegistroAuditoria;
import mx.uv.securevault.cliente.auditoria.ProxyAuditoriaPrueba;
import mx.uv.securevault.cliente.auditoria.ResultadoRegistro;
import mx.uv.securevault.cliente.ordenes.OrdenSupervisor;
import mx.uv.securevault.cliente.ordenes.PreparacionPerfilesTest;
import mx.uv.securevault.cliente.ordenes.ProxySupervisorPrueba;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class VistasAccesoTest {
    private static ProxyAccesoPrueba proxy;
    private static ProxySupervisorPrueba proxySupervisor;
    private static ProxyAuditoriaPrueba proxyAuditor;
    private final AtomicReference<SesionCliente> recibida = new AtomicReference<>();
    private Scene escena;
    private FXMLLoginController control;
    private FXMLOperadorController operador;
    private FXMLSupervisorController supervisor;
    private FXMLAuditorController auditor;

    @BeforeClass
    public static void preparar() throws Exception {
        new JFXPanel();
        Platform.setImplicitExit(false);
        proxy = new ProxyAccesoPrueba();
        proxySupervisor = new ProxySupervisorPrueba();
        proxyAuditor = new ProxyAuditoriaPrueba();
    }

    @AfterClass
    public static void terminar() throws Exception {
        proxy.close();
        proxySupervisor.close();
        proxyAuditor.close();
    }

    private void crearLogin() {
        try {
            FXMLLoader carga = new FXMLLoader(getClass().getResource("/vistas/FXMLLogin.fxml"));
            Parent raiz = carga.load();
            control = carga.getController();
            control.configurar(proxy.servicio(), new Consumer<SesionCliente>() {
                @Override
                public void accept(SesionCliente sesion) {
                    recibida.set(sesion);
                }
            });
            escena = new Scene(raiz);
            raiz.applyCss();
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private void ingresarCredenciales() {
        ((TextField) escena.lookup("#usuario")).setText("persona-prueba");
        TextField campo = (TextField) escena.lookup("#contrasenia");
        for (char caracter : ProxyAccesoPrueba.CONTRASENIA.toCharArray()) {
            campo.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, String.valueOf(caracter),
                    "", KeyCode.UNDEFINED, false, false, false, false));
        }
        assertFalse(campo.getText().contains("Clave"));
        ((Button) escena.lookup("#entrar")).fire();
    }

    private void capturarCodigo(String codigo) {
        ((Button) escena.lookup("#limpiar-mfa")).fire();
        for (char digito : codigo.toCharArray()) {
            ((Button) escena.lookup("#digito-" + digito)).fire();
        }
        ((Button) escena.lookup("#verificar-mfa")).fire();
    }

    @Test
    public void cargaLoginCompletaMfaYUsaLaSesionRecibida() throws Exception {
        ejecutarFx(this::crearLogin);
        ejecutarFx(this::ingresarCredenciales);
        esperarMfa();
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                assertFalse(escena.lookup("#credenciales").isVisible());
                assertTrue(((Label) escena.lookup("#correo")).getText().contains("p***@ejemplo.test"));
                capturarCodigo("482913");
            }
        });
        esperarSesion();
        assertEquals("persona-prueba", recibida.get().getUsuario());
        assertEquals(RolCliente.SUPERVISOR, recibida.get().getRol());
        assertEquals("Sesión cerrada.", proxy.servicio().cerrar(recibida.get()));
        ejecutarFx(control::limpiarSecretos);
    }

    @Test
    public void permiteCorregirCodigoYCancelarSinVolverACrearLaSesion() throws Exception {
        ejecutarFx(this::crearLogin);
        ejecutarFx(this::ingresarCredenciales);
        esperarMfa();
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                capturarCodigo("1");
                assertTrue(escena.lookup("#formularioMfa").isVisible());
                assertTrue(((Label) escena.lookup("#estado-login")).getText().contains("seis"));
                capturarCodigo("000000");
            }
        });
        esperarMfa();
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                assertTrue(((Label) escena.lookup("#estado-login")).getText().contains("restantes"));
                ((Button) escena.lookup("#cancelar-mfa")).fire();
                assertTrue(escena.lookup("#credenciales").isVisible());
                assertFalse(escena.lookup("#formularioMfa").isVisible());
                assertEquals("", ((Label) escena.lookup("#codigo-mfa")).getText());
            }
        });
        assertNull(recibida.get());
    }

    @Test
    public void cargaLosTresPerfilesConCierreRealYOperacionesPendientesDeshabilitadas() throws Exception {
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                for (RolCliente rol : RolCliente.values()) {
                    comprobarPerfil(rol);
                }
            }
        });
    }

    private void comprobarPerfil(RolCliente rol) {
        try (SesionCliente sesion = new SesionCliente(ProxyAccesoPrueba.datosSesion("persona-prueba", rol))) {
            FXMLLoader carga = new FXMLLoader(getClass().getResource("/vistas/" + rol.getVista()));
            Parent contenido = carga.load();
            AtomicBoolean cierre = new AtomicBoolean();
            Runnable cerrar = new Runnable() {
                @Override
                public void run() {
                    cierre.set(true);
                }
            };
            Object controlador = carga.getController();
            configurarPerfil(controlador, sesion, cerrar);
            Scene perfil = new Scene(contenido);
            contenido.applyCss();
            assertTrue(((Label) perfil.lookup("#identidad-sesion")).getText().contains("persona-prueba"));
            comprobarOperaciones(perfil, rol);
            ((Button) perfil.lookup("#salir")).fire();
            assertTrue(cierre.get());
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private void configurarPerfil(Object controlador, SesionCliente sesion, Runnable cerrar) {
        if (controlador instanceof FXMLOperadorController) {
            ((FXMLOperadorController) controlador).configurarSesion(sesion, cerrar);
        } else if (controlador instanceof FXMLSupervisorController) {
            ((FXMLSupervisorController) controlador).configurarServicio(proxySupervisor.servicio());
            ((FXMLSupervisorController) controlador).configurarSesion(sesion, cerrar);
        } else {
            ((FXMLAuditorController) controlador).configurarServicio(proxyAuditor.servicio());
            ((FXMLAuditorController) controlador).configurarSesion(sesion, cerrar);
        }
    }

    private void comprobarOperaciones(Scene perfil, RolCliente rol) {
        if (rol == RolCliente.OPERADOR) {
            assertTrue(perfil.lookup("#agregar-pendiente").isDisabled());
            assertFalse(perfil.lookup("#revisar-orden").isDisabled());
            assertFalse(perfil.lookup("#monto").isDisabled());
        } else if (rol == RolCliente.SUPERVISOR) {
            assertTrue(perfil.lookup("#aprobar").isDisabled());
            assertTrue(perfil.lookup("#rechazar").isDisabled());
        } else {
            assertTrue(perfil.lookup("#verificar").isDisabled());
        }
    }

    @Test
    public void operadorFiltraMontoRevisaRespaldosYDescartaResumenAlEditar() throws Exception {
        File respaldo = File.createTempFile("securevault-respaldo-", ".pdf");
        Files.write(respaldo.toPath(), "%PDF-1.4 prueba".getBytes(StandardCharsets.US_ASCII));
        try (SesionCliente sesion = new SesionCliente(
                ProxyAccesoPrueba.datosSesion("persona-prueba", RolCliente.OPERADOR))) {
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    crearOperador(sesion);
                    TextField campo = (TextField) escena.lookup("#monto");
                    campo.setText("12.34");
                    for (String invalido : new String[]{"12.345", "abc", "-5", "1000000.01", "1e2", "0.00"}) {
                        campo.setText(invalido);
                        assertEquals("12.34", campo.getText());
                    }
                    campo.setText("1000000.00");
                    assertEquals("1000000.00", campo.getText());
                    campo.setText("0.01");
                    assertEquals("0.01", campo.getText());
                    ((TextField) escena.lookup("#beneficiario")).setText("Persona destinataria");
                    ((TextArea) escena.lookup("#descripcion")).setText("Pago de prueba");
                    operador.agregarArchivos(Arrays.asList(respaldo));
                }
            });
            esperarRevision();
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    assertEquals(1, ((ListView<?>) escena.lookup("#respaldos")).getItems().size());
                    ((Button) escena.lookup("#revisar-orden")).fire();
                }
            });
            esperarRevision();
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    String resumen = ((TextArea) escena.lookup("#resumen")).getText();
                    assertTrue(resumen.contains("0.01 MXN"));
                    assertTrue(resumen.contains(respaldo.getName()));
                    assertTrue(resumen.contains("todavía no se ha enviado"));
                    assertFalse(escena.lookup("#agregar-pendiente").isDisabled());
                    ((TextField) escena.lookup("#beneficiario")).setText("Otra persona");
                    assertEquals("", ((TextArea) escena.lookup("#resumen")).getText());
                    ListView<?> lista = (ListView<?>) escena.lookup("#respaldos");
                    lista.getSelectionModel().select(0);
                    ((Button) escena.lookup("#quitar")).fire();
                    assertTrue(lista.getItems().isEmpty());
                    operador.limpiar();
                    assertEquals("", ((TextField) escena.lookup("#monto")).getText());
                }
            });
        } finally {
            Files.deleteIfExists(respaldo.toPath());
        }
    }

    private void crearOperador(SesionCliente sesion) {
        try {
            FXMLLoader carga = new FXMLLoader(getClass().getResource("/vistas/FXMLOperador.fxml"));
            Parent contenido = carga.load();
            operador = carga.getController();
            operador.configurarSesion(sesion, new Runnable() {
                @Override
                public void run() {
                }
            });
            escena = new Scene(contenido);
            contenido.applyCss();
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    public void operadorPermiteAgregarOtroRespaldoAlQuitarUnoDeCinco() throws Exception {
        java.util.List<File> archivos = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            File archivo = File.createTempFile("securevault-limite-", ".pdf");
            Files.write(archivo.toPath(), "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
            archivos.add(archivo);
        }
        try (SesionCliente sesion = new SesionCliente(
                ProxyAccesoPrueba.datosSesion("persona-prueba", RolCliente.OPERADOR))) {
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    crearOperador(sesion);
                    operador.agregarArchivos(archivos);
                }
            });
            esperarRevision();
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    assertTrue(escena.lookup("#seleccionar").isDisabled());
                    ((ListView<?>) escena.lookup("#respaldos")).getSelectionModel().select(0);
                    ((Button) escena.lookup("#quitar")).fire();
                    assertFalse(escena.lookup("#seleccionar").isDisabled());
                    assertEquals(4, ((ListView<?>) escena.lookup("#respaldos")).getItems().size());
                    operador.limpiar();
                }
            });
        } finally {
            for (File archivo : archivos) {
                Files.deleteIfExists(archivo.toPath());
            }
        }
    }

    private void esperarRevision() throws Exception {
        AtomicBoolean lista = new AtomicBoolean();
        for (int i = 0; i < 200; i++) {
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    lista.set(!escena.lookup("#revisar-orden").isDisabled());
                }
            });
            if (lista.get()) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No terminó la revisión de documentos");
    }

    @Test
    public void supervisorConsultaDetalleYActualizaSinReutilizarElDetalleAnterior() throws Exception {
        AtomicReference<FXMLSupervisorController> referencia = new AtomicReference<>();
        try (SesionCliente sesion = new SesionCliente(
                ProxyAccesoPrueba.datosSesion("persona-prueba", RolCliente.SUPERVISOR))) {
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    FXMLSupervisorController supervisor = (FXMLSupervisorController) cargarVista("FXMLSupervisor.fxml");
                    referencia.set(supervisor);
                    supervisor.configurarServicio(proxySupervisor.servicio());
                    supervisor.configurarSesion(sesion, new Runnable() {
                        @Override public void run() { }
                    });
                    assertTrue(escena.lookup("#actualizar").isDisabled());
                }
            });
            esperarSupervisor(referencia.get());
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    assertFalse(escena.lookup("#actualizar").isDisabled());
                    javafx.scene.control.TableView<?> tabla = (javafx.scene.control.TableView<?>) escena.lookup("#tabla");
                    assertEquals(1, tabla.getItems().size());
                    tabla.getSelectionModel().select(0);
                }
            });
            esperarSupervisor(referencia.get());
            comprobarDetalleSupervisor(referencia.get());
            esperarSupervisor(referencia.get());
            ejecutarFx(referencia.get()::limpiar);
        }
    }

    private void comprobarDetalleSupervisor(FXMLSupervisorController supervisor) throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(((TextArea) escena.lookup("#detalle")).getText().contains("125.50 MXN"));
                javafx.scene.control.TableView<?> documentos =
                        (javafx.scene.control.TableView<?>) escena.lookup("#documentos");
                assertEquals(1, documentos.getItems().size());
                assertTrue(((Label) escena.lookup("#firmaSolicitante")).getText().contains("verificada por Core"));
                documentos.getSelectionModel().select(0);
                assertFalse(escena.lookup("#descargar").isDisabled());
                assertFalse(escena.lookup("#aprobar").isDisabled());
                assertFalse(escena.lookup("#rechazar").isDisabled());
                supervisor.actualizarOrdenes();
                assertTrue(((TextArea) escena.lookup("#detalle")).getText().isEmpty());
                assertTrue(escena.lookup("#descargar").isDisabled());
            }
        });
    }

    private void crearSupervisor(ProxySupervisorPrueba remoto, SesionCliente sesion) throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                supervisor = (FXMLSupervisorController) cargarVista("FXMLSupervisor.fxml");
                supervisor.configurarServicio(remoto.servicio());
                supervisor.configurarFirma(firmadorSupervisor(remoto));
                supervisor.configurarSesion(sesion, new Runnable() {
                    @Override public void run() { }
                });
            }
        });
        esperarSupervisor(supervisor);
        seleccionarOrdenSupervisor();
    }

    private void seleccionarOrdenSupervisor() throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                ((javafx.scene.control.TableView<?>) escena.lookup("#tabla")).getSelectionModel().select(0);
            }
        });
        esperarSupervisor(supervisor);
    }

    private DialogosCliente.Firmador firmadorSupervisor(ProxySupervisorPrueba remoto) {
        DialogosCliente.Firmador firmador = new DialogosCliente.Firmador() {
            @Override
            public Optional<byte[]> firmar(Window propietario, String usuario, byte[] datos) {
                assertTrue(supervisor.estaOcupado());
                Optional<byte[]> firma = Optional.of(remoto.firmar(datos));
                return firma;
            }
        };
        return firmador;
    }

    private void solicitarDecision(String boton) throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertFalse(escena.lookup(boton).isDisabled());
                ((Button) escena.lookup(boton)).fire();
            }
        });
        esperarSupervisor(supervisor);
    }

    private void confirmarDecision(String codigo) throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                for (char digito : codigo.toCharArray()) {
                    ((Button) escena.lookup("#digito-" + digito)).fire();
                }
                assertFalse(escena.lookup("#firmarDecision").isDisabled());
                ((Button) escena.lookup("#firmarDecision")).fire();
            }
        });
        esperarSupervisor(supervisor);
    }

    @Test
    public void supervisorApruebaYRechazaConCodigoYFirmaSinPermitirOtraResolucion() throws Exception {
        for (OrdenSupervisor.TipoDecision tipo : OrdenSupervisor.TipoDecision.values()) {
            try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                    SesionCliente sesion = new SesionCliente(
                            ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
                crearSupervisor(remoto, sesion);
                try {
                    String boton = "#aprobar";
                    if (tipo == OrdenSupervisor.TipoDecision.RECHAZADA) {
                        boton = "#rechazar";
                    }
                    solicitarDecision(boton);
                    confirmarDecision("482913");
                    ejecutarFx(new Runnable() {
                        @Override public void run() {
                            assertTrue(((Label) escena.lookup("#estado")).getText().contains("confirmada: " + tipo.name()));
                            assertFalse(escena.lookup("#confirmacion").isVisible());
                            assertEquals("", ((Label) escena.lookup("#codigo-mfa")).getText());
                            assertTrue(escena.lookup("#aprobar").isDisabled());
                            assertTrue(escena.lookup("#rechazar").isDisabled());
                        }
                    });
                    assertEquals(1, remoto.codigosEnviados);
                    assertEquals(1, remoto.firmasSolicitadas);
                    assertEquals(1, remoto.decisionesRecibidas);
                } finally {
                    ejecutarFx(supervisor::limpiar);
                }
            }
        }
    }

    @Test
    public void supervisorCorrigePinSinAbrirOtraVezLaFirmaNiSolicitarOtroCorreo() throws Exception {
        try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
            crearSupervisor(remoto, sesion);
            try {
                solicitarDecision("#aprobar");
                confirmarDecision("000000");
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((Label) escena.lookup("#estado")).getText().contains("Intentos restantes"));
                        assertEquals("Confirmar decisión", ((Button) escena.lookup("#firmarDecision")).getText());
                        assertEquals("", ((Label) escena.lookup("#codigo-mfa")).getText());
                    }
                });
                confirmarDecision("482913");
                assertEquals("APROBADA", remoto.estadoOrden);
                assertEquals(1, remoto.codigosEnviados);
                assertEquals(1, remoto.firmasSolicitadas);
                assertEquals(2, remoto.decisionesRecibidas);
            } finally {
                ejecutarFx(supervisor::limpiar);
            }
        }
    }

    @Test
    public void supervisorCancelaLaFirmaYElMfaSinEnviarUnaDecision() throws Exception {
        try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
            crearSupervisor(remoto, sesion);
            try {
                solicitarDecision("#rechazar");
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        supervisor.configurarFirma(new DialogosCliente.Firmador() {
                            @Override public Optional<byte[]> firmar(Window propietario, String usuario, byte[] datos) {
                                return Optional.empty();
                            }
                        });
                    }
                });
                confirmarDecision("482913");
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((Label) escena.lookup("#estado")).getText().contains("Firma cancelada"));
                        assertTrue(escena.lookup("#confirmacion").isVisible());
                        supervisor.cancelarConfirmacion();
                        assertFalse(escena.lookup("#confirmacion").isVisible());
                        assertFalse(escena.lookup("#aprobar").isDisabled());
                        assertEquals("", ((Label) escena.lookup("#codigo-mfa")).getText());
                    }
                });
                assertEquals("PENDIENTE", remoto.estadoOrden);
                assertEquals(0, remoto.decisionesRecibidas);
            } finally {
                ejecutarFx(supervisor::limpiar);
            }
        }
    }

    @Test
    public void supervisorConsultaElEstadoTrasPerderLaRespuestaSinReenviarElPin() throws Exception {
        try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
            crearSupervisor(remoto, sesion);
            try {
                remoto.perderRespuestaDecision = true;
                solicitarDecision("#aprobar");
                confirmarDecision("482913");
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((Label) escena.lookup("#estado")).getText().contains("Actualiza las órdenes"));
                        assertTrue(escena.lookup("#aprobar").isDisabled());
                        assertFalse(escena.lookup("#confirmacion").isVisible());
                        supervisor.actualizarOrdenes();
                    }
                });
                esperarSupervisor(supervisor);
                seleccionarOrdenSupervisor();
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((TextArea) escena.lookup("#detalle")).getText().contains("Estado: APROBADA"));
                        assertTrue(escena.lookup("#aprobar").isDisabled());
                    }
                });
                assertEquals(1, remoto.decisionesRecibidas);
            } finally {
                ejecutarFx(supervisor::limpiar);
            }
        }
    }

    @Test
    public void supervisorPermiteSolicitarOtroCodigoCuandoVenceElAnterior() throws Exception {
        try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
            crearSupervisor(remoto, sesion);
            try {
                remoto.vigenciaCodigo = 1;
                solicitarDecision("#aprobar");
                esperarCodigoVencido();
                remoto.vigenciaCodigo = 120;
                solicitarDecision("#reenviarCodigo");
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertFalse(escena.lookup("#firmarDecision").isDisabled());
                        assertTrue(((Label) escena.lookup("#correoConfirmacion")).getText().contains("s***@ejemplo.test"));
                    }
                });
                assertEquals(2, remoto.codigosEnviados);
                assertEquals(0, remoto.decisionesRecibidas);
            } finally {
                ejecutarFx(supervisor::limpiar);
            }
        }
    }

    private void esperarCodigoVencido() throws Exception {
        AtomicBoolean vencido = new AtomicBoolean();
        for (int intento = 0; intento < 200 && !vencido.get(); intento++) {
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    vencido.set(escena.lookup("#firmarDecision").isDisabled()
                            && ((Label) escena.lookup("#estado")).getText().contains("expiró"));
                }
            });
            if (!vencido.get()) {
                Thread.sleep(25);
            }
        }
        assertTrue("No se actualizó el vencimiento del código", vencido.get());
    }

    @Test
    public void supervisorBloqueaBotonesDeOrdenPropiaAlteradaOResuelta() throws Exception {
        for (int caso = 0; caso < 3; caso++) {
            try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                    SesionCliente sesion = new SesionCliente(
                            ProxyAccesoPrueba.datosSesion("supervisor_prueba", RolCliente.SUPERVISOR))) {
                if (caso == 0) {
                    remoto.operadorId = sesion.getIdUsuario();
                } else if (caso == 1) {
                    remoto.firmaValida = false;
                } else {
                    remoto.estadoOrden = "APROBADA";
                }
                crearSupervisor(remoto, sesion);
                try {
                    ejecutarFx(new Runnable() {
                        @Override public void run() {
                            assertTrue(escena.lookup("#aprobar").isDisabled());
                            assertTrue(escena.lookup("#rechazar").isDisabled());
                            supervisor.prepararConfirmacion(OrdenSupervisor.TipoDecision.APROBADA);
                            assertFalse(escena.lookup("#confirmacion").isVisible());
                        }
                    });
                    assertEquals(0, remoto.codigosEnviados);
                } finally {
                    ejecutarFx(supervisor::limpiar);
                }
            }
        }
    }

    private void esperarSupervisor(FXMLSupervisorController supervisor) throws Exception {
        for (int intento = 0; intento < 200; intento++) {
            AtomicBoolean ocupado = new AtomicBoolean();
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    ocupado.set(supervisor.estaOcupado());
                }
            });
            if (!ocupado.get()) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No terminó la consulta del Supervisor");
    }

    @Test
    public void supervisorNotificaSesionRevocadaSinMostrarUnaConsultaExitosa() throws Exception {
        AtomicReference<FXMLSupervisorController> referencia = new AtomicReference<>();
        AtomicReference<String> aviso = new AtomicReference<>();
        try (ProxySupervisorPrueba remoto = new ProxySupervisorPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("persona-prueba", RolCliente.SUPERVISOR))) {
            remoto.error = "TOKEN_REVOCADO";
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    FXMLSupervisorController supervisor = (FXMLSupervisorController) cargarVista("FXMLSupervisor.fxml");
                    referencia.set(supervisor);
                    supervisor.configurarServicio(remoto.servicio());
                    supervisor.configurarSesion(sesion, new Runnable() {
                        @Override public void run() { }
                    }, aviso::set);
                }
            });
            esperarSupervisor(referencia.get());
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    assertTrue(aviso.get().contains("TOKEN_REVOCADO"));
                    assertTrue(((javafx.scene.control.TableView<?>) escena.lookup("#tabla")).getItems().isEmpty());
                    assertTrue(escena.lookup("#descargar").isDisabled());
                    referencia.get().limpiar();
                }
            });
        }
    }

    @Test
    public void auditorMuestraCausasResultadosYConservaLaConsultaAnteUnFallo() throws Exception {
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                FXMLAuditorController auditor = (FXMLAuditorController) cargarVista("FXMLAuditor.fxml");
                RegistroAuditoria primero = PreparacionPerfilesTest.registro(1);
                RegistroAuditoria segundo = PreparacionPerfilesTest.registro(2);
                auditor.mostrarRegistros(Arrays.asList(primero, segundo));
                auditor.mostrarVerificacion(Arrays.asList(
                        new ResultadoRegistro(primero, true, ""),
                        new ResultadoRegistro(segundo, false, "Hash anterior distinto")), java.time.Instant.now());
                javafx.scene.control.TableView<?> tabla = (javafx.scene.control.TableView<?>) escena.lookup("#tablaBitacora");
                javafx.scene.control.TableView<?> resultados = (javafx.scene.control.TableView<?>) escena.lookup("#resultados");
                assertEquals(5, tabla.getColumns().size());
                assertEquals(6, resultados.getColumns().size());
                assertEquals(2, resultados.getItems().size());
                assertTrue(((Label) escena.lookup("#estadoIntegridad")).getText().contains("Integridad comprometida"));
                auditor.mostrarFalloConsulta();
                assertEquals(2, tabla.getItems().size());
                assertTrue(((Label) escena.lookup("#estadoConsulta")).getText().contains("consulta anterior"));
                auditor.mostrarFalloVerificacion();
                assertEquals(2, resultados.getItems().size());
                auditor.mostrarVerificacion(java.util.Collections.emptyList(), java.time.Instant.now());
                String vacio = ((Label) escena.lookup("#estadoIntegridad")).getText();
                assertTrue(vacio.contains("No había registros"));
                assertFalse(vacio.contains("Sin inconsistencias"));
                auditor.mostrarRegistros(java.util.Collections.emptyList());
                assertTrue(resultados.getItems().isEmpty());
                assertTrue(escena.lookup("#verificar").isDisabled());
                auditor.limpiar();
            }
        });
    }

    private void crearAuditor(ProxyAuditoriaPrueba remoto, SesionCliente sesion) throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                auditor = (FXMLAuditorController) cargarVista("FXMLAuditor.fxml");
                auditor.configurarServicio(remoto.servicio());
                auditor.configurarSesion(sesion, new Runnable() {
                    @Override public void run() { }
                });
            }
        });
        esperarAuditor();
    }

    private void esperarAuditor() throws Exception {
        for (int intento = 0; intento < 200; intento++) {
            AtomicBoolean ocupado = new AtomicBoolean();
            ejecutarFx(new Runnable() {
                @Override public void run() { ocupado.set(auditor.estaOcupado()); }
            });
            if (!ocupado.get()) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No terminó la operación del Auditor");
    }

    private void ejecutarAuditoria() throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertFalse(escena.lookup("#verificar").isDisabled());
                ((Button) escena.lookup("#verificar")).fire();
                assertTrue(escena.lookup("#verificar").isDisabled());
                assertTrue(escena.lookup("#actualizarBitacora").isDisabled());
            }
        });
        esperarAuditor();
    }

    @Test
    public void auditorConsultaVerificaYDistingueFallosDeOrdenesConSuDetalleCompleto() throws Exception {
        try (ProxyAuditoriaPrueba remoto = new ProxyAuditoriaPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("auditor_prueba", RolCliente.OFICIAL_SEGURIDAD))) {
            crearAuditor(remoto, sesion);
            try {
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        javafx.scene.control.TableView<?> tabla =
                                (javafx.scene.control.TableView<?>) escena.lookup("#tablaBitacora");
                        assertEquals(1, tabla.getItems().size());
                        tabla.getSelectionModel().select(0);
                        assertTrue(((TextArea) escena.lookup("#detalleSeleccionado")).getText().contains("Detalle completo"));
                    }
                });
                ejecutarAuditoria();
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((Label) escena.lookup("#estadoIntegridad")).getText().contains("Sin inconsistencias"));
                    }
                });
                remoto.ordenAlterada = true;
                ejecutarAuditoria();
                comprobarResultadoOrden();
            } finally {
                ejecutarFx(auditor::limpiar);
            }
        }
    }

    private void comprobarResultadoOrden() throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                javafx.scene.control.TableView<?> tabla =
                        (javafx.scene.control.TableView<?>) escena.lookup("#resultados");
                assertEquals(2, tabla.getItems().size());
                assertEquals("Bitácora", ((ResultadoRegistro) tabla.getItems().get(0)).getOrigen());
                assertEquals("Orden", ((ResultadoRegistro) tabla.getItems().get(1)).getOrigen());
                tabla.getSelectionModel().select(1);
                assertTrue(((TextArea) escena.lookup("#detalleSeleccionado")).getText().contains("firma del autorizador"));
                assertTrue(((Label) escena.lookup("#estadoIntegridad")).getText().contains("Integridad comprometida"));
                assertTrue(((Label) escena.lookup("#estadoIntegridad")).getText().contains("Órdenes: 1"));
            }
        });
    }

    @Test
    public void auditorConservaLosResultadosAnterioresSiFallaOtraConsultaOVerificacion() throws Exception {
        try (ProxyAuditoriaPrueba remoto = new ProxyAuditoriaPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("auditor_prueba", RolCliente.OFICIAL_SEGURIDAD))) {
            crearAuditor(remoto, sesion);
            try {
                ejecutarAuditoria();
                remoto.omitirOrdenes = true;
                ejecutarAuditoria();
                remoto.errorConsulta = "CORE_NO_DISPONIBLE";
                ejecutarFx(new Runnable() {
                    @Override public void run() { ((Button) escena.lookup("#actualizarBitacora")).fire(); }
                });
                esperarAuditor();
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertEquals(2, ((javafx.scene.control.TableView<?>) escena.lookup("#resultados")).getItems().size());
                        assertEquals(1, ((javafx.scene.control.TableView<?>) escena.lookup("#tablaBitacora")).getItems().size());
                        assertTrue(((Label) escena.lookup("#estadoConsulta")).getText().contains("consulta anterior"));
                        Label estado = (Label) escena.lookup("#estadoIntegridad");
                        assertTrue(estado.getText().contains("revisión anterior"));
                        assertEquals("", estado.getStyle());
                    }
                });
            } finally {
                ejecutarFx(auditor::limpiar);
            }
        }
    }

    @Test
    public void auditorNoPresentaUnaRespuestaVaciaComoIntegridadConfirmada() throws Exception {
        try (ProxyAuditoriaPrueba remoto = new ProxyAuditoriaPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("auditor_prueba", RolCliente.OFICIAL_SEGURIDAD))) {
            remoto.vacia = true;
            crearAuditor(remoto, sesion);
            try {
                ejecutarAuditoria();
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        Label estado = (Label) escena.lookup("#estadoIntegridad");
                        assertTrue(estado.getText().contains("No había registros"));
                        assertFalse(estado.getText().contains("Sin inconsistencias"));
                        assertEquals("", estado.getStyle());
                        assertTrue(((javafx.scene.control.TableView<?>) escena.lookup("#resultados")).getItems().isEmpty());
                    }
                });
            } finally {
                ejecutarFx(auditor::limpiar);
            }
        }
    }

    @Test
    public void auditorNotificaLaSesionRevocadaYNoInventaRegistros() throws Exception {
        AtomicReference<String> aviso = new AtomicReference<>();
        try (ProxyAuditoriaPrueba remoto = new ProxyAuditoriaPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("auditor_prueba", RolCliente.OFICIAL_SEGURIDAD))) {
            remoto.errorConsulta = "TOKEN_REVOCADO";
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    auditor = (FXMLAuditorController) cargarVista("FXMLAuditor.fxml");
                    auditor.configurarServicio(remoto.servicio());
                    auditor.configurarSesion(sesion, new Runnable() {
                        @Override public void run() { }
                    }, aviso::set);
                }
            });
            esperarAuditor();
            try {
                assertTrue(aviso.get().contains("TOKEN_REVOCADO"));
                ejecutarFx(new Runnable() {
                    @Override public void run() {
                        assertTrue(((javafx.scene.control.TableView<?>) escena.lookup("#tablaBitacora")).getItems().isEmpty());
                    }
                });
            } finally {
                ejecutarFx(auditor::limpiar);
            }
        }
    }

    @Test
    public void auditorIgnoraUnaRespuestaQueLlegaDespuesDeLimpiarElPerfil() throws Exception {
        try (ProxyAuditoriaPrueba remoto = new ProxyAuditoriaPrueba();
                SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("auditor_prueba", RolCliente.OFICIAL_SEGURIDAD))) {
            crearAuditor(remoto, sesion);
            remoto.pausar();
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    ((Button) escena.lookup("#verificar")).fire();
                    assertTrue(auditor.estaOcupado());
                    assertTrue(escena.lookup("#actualizarBitacora").isDisabled());
                }
            });
            assertTrue(remoto.recibida.await(5, TimeUnit.SECONDS));
            ejecutarFx(auditor::limpiar);
            remoto.continuar();
            esperarAuditor();
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    assertTrue(((javafx.scene.control.TableView<?>) escena.lookup("#resultados")).getItems().isEmpty());
                    assertEquals("", ((Label) escena.lookup("#estadoIntegridad")).getText());
                    assertTrue(escena.lookup("#verificar").isDisabled());
                }
            });
        }
    }

    private Object cargarVista(String archivo) {
        try {
            FXMLLoader carga = new FXMLLoader(getClass().getResource("/vistas/" + archivo));
            Parent contenido = carga.load();
            escena = new Scene(contenido);
            contenido.applyCss();
            Object controlador = carga.getController();
            return controlador;
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    public void pruebaConexionDesdeElLoginSinAbrirOtraVistaNiCrearSesion() throws Exception {
        ejecutarFx(this::crearLogin);
        ejecutarFx(new Runnable() {
            @Override public void run() {
                ((Button) escena.lookup("#abrir-conexion")).fire();
                assertTrue(control.estaOcupado());
                assertTrue(escena.lookup("#abrir-conexion").isDisabled());
            }
        });
        AtomicBoolean lista = new AtomicBoolean();
        for (int intento = 0; intento < 200 && !lista.get(); intento++) {
            ejecutarFx(new Runnable() {
                @Override public void run() {
                    lista.set(!control.estaOcupado());
                }
            });
            if (!lista.get()) {
                Thread.sleep(25);
            }
        }
        assertTrue("No terminó la prueba de conexión", lista.get());
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertEquals("Servidor disponible", ((Label) escena.lookup("#estado-login")).getText());
                assertTrue(escena.lookup("#credenciales").isVisible());
                assertFalse(escena.lookup("#formularioMfa").isVisible());
                assertFalse(escena.lookup("#abrir-conexion").isDisabled());
            }
        });
        assertNull(recibida.get());
    }

    private void esperarMfa() throws Exception {
        AtomicBoolean lista = new AtomicBoolean();
        for (int i = 0; i < 200; i++) {
            ejecutarFx(new Runnable() {
                @Override
                public void run() {
                    lista.set(escena.lookup("#formularioMfa").isVisible() && !control.estaOcupado());
                }
            });
            if (lista.get()) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No apareció la captura MFA");
    }

    private void esperarSesion() throws Exception {
        for (int i = 0; i < 200; i++) {
            if (recibida.get() != null) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No se recibió la sesión");
    }

    private static void ejecutarFx(Runnable accion) throws Exception {
        CountDownLatch terminado = new CountDownLatch(1);
        AtomicReference<Throwable> fallo = new AtomicReference<>();
        Platform.runLater(new Runnable() {
            @Override
            public void run() {
                try {
                    accion.run();
                } catch (Throwable ex) {
                    fallo.set(ex);
                } finally {
                    terminado.countDown();
                }
            }
        });
        assertTrue("La tarea JavaFX no terminó", terminado.await(10, TimeUnit.SECONDS));
        if (fallo.get() != null) {
            throw new AssertionError(fallo.get());
        }
    }
}
