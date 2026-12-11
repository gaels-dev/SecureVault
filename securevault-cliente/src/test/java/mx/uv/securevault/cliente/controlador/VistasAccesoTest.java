package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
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
import mx.uv.securevault.cliente.auditoria.InformeIntegridad;
import mx.uv.securevault.cliente.auditoria.RegistroAuditoria;
import mx.uv.securevault.cliente.auditoria.ResultadoRegistro;
import mx.uv.securevault.cliente.ordenes.DecisionOrden;
import mx.uv.securevault.cliente.ordenes.DocumentoOrden;
import mx.uv.securevault.cliente.ordenes.OrdenSupervisor;
import mx.uv.securevault.cliente.ordenes.PreparacionPerfilesTest;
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
    private final AtomicReference<SesionCliente> recibida = new AtomicReference<>();
    private Scene escena;
    private FXMLLoginController control;
    private FXMLOperadorController operador;

    @BeforeClass
    public static void preparar() throws Exception {
        new JFXPanel();
        Platform.setImplicitExit(false);
        proxy = new ProxyAccesoPrueba();
    }

    @AfterClass
    public static void terminar() throws Exception {
        proxy.close();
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
            }, new Runnable() {
                @Override
                public void run() {
                    fail("No debe abrir la prueba de conexión");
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
            ((FXMLSupervisorController) controlador).configurarSesion(sesion, cerrar);
        } else {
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
    public void supervisorMuestraDetalleRespaldosYPermiteCancelarLaPreparacionMfa() throws Exception {
        ejecutarFx(new Runnable() {
            @Override
            public void run() {
                try (SesionCliente sesion = new SesionCliente(
                        ProxyAccesoPrueba.datosSesion("persona-prueba", RolCliente.SUPERVISOR))) {
                    FXMLSupervisorController supervisor = (FXMLSupervisorController) cargarVista("FXMLSupervisor.fxml");
                    supervisor.configurarSesion(sesion, new Runnable() {
                        @Override public void run() { }
                    });
                    OrdenSupervisor orden = PreparacionPerfilesTest.orden();
                    byte[] contenido = "%PDF-1.4".getBytes(StandardCharsets.US_ASCII);
                    orden.establecerDocumentos(Arrays.asList(new DocumentoOrden(1, "respaldo.pdf",
                            contenido.length, mx.uv.securevault.common.seguridad.HashSHA256.calcularHex(contenido))));
                    orden.establecerFirmaVerificada(new byte[]{1, 2, 3});
                    supervisor.mostrarOrdenes(Arrays.asList(orden));
                    ((javafx.scene.control.TableView<?>) escena.lookup("#tabla")).getSelectionModel().select(0);
                    assertTrue(((TextArea) escena.lookup("#detalle")).getText().contains("125.50 MXN"));
                    assertEquals(1, ((javafx.scene.control.TableView<?>) escena.lookup("#documentos")).getItems().size());
                    assertTrue(((Label) escena.lookup("#firmaSolicitante")).getText().contains("verificada por Core"));
                    supervisor.prepararConfirmacion(DecisionOrden.Tipo.APROBADA);
                    assertTrue(escena.lookup("#confirmacion").isVisible());
                    assertTrue(((Label) escena.lookup("#vigenciaConfirmacion")).getText().contains("no se ha solicitado"));
                    ((Button) escena.lookup("#digito-4")).fire();
                    supervisor.cancelarConfirmacion();
                    assertFalse(escena.lookup("#confirmacion").isVisible());
                    assertEquals("", ((Label) escena.lookup("#codigo-mfa")).getText());
                    assertTrue(escena.lookup("#descargar").isDisabled());
                    assertTrue(escena.lookup("#firmarDecision").isDisabled());
                    supervisor.limpiar();
                    assertTrue(((javafx.scene.control.TableView<?>) escena.lookup("#tabla")).getItems().isEmpty());
                } catch (Exception ex) {
                    throw new AssertionError(ex);
                }
            }
        });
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
                auditor.mostrarVerificacion(new InformeIntegridad(Arrays.asList(
                        new ResultadoRegistro(primero, true, ""),
                        new ResultadoRegistro(segundo, false, "Hash anterior distinto")), java.time.Instant.now()));
                javafx.scene.control.TableView<?> tabla = (javafx.scene.control.TableView<?>) escena.lookup("#tablaBitacora");
                javafx.scene.control.TableView<?> resultados = (javafx.scene.control.TableView<?>) escena.lookup("#resultados");
                assertEquals(5, tabla.getColumns().size());
                assertEquals(5, resultados.getColumns().size());
                assertEquals(2, resultados.getItems().size());
                assertTrue(((Label) escena.lookup("#estadoIntegridad")).getText().contains("Integridad comprometida"));
                auditor.mostrarFalloConsulta();
                assertEquals(2, tabla.getItems().size());
                assertTrue(((Label) escena.lookup("#estadoConsulta")).getText().contains("consulta anterior"));
                auditor.mostrarFalloVerificacion();
                assertEquals(2, resultados.getItems().size());
                auditor.mostrarRegistros(java.util.Collections.emptyList());
                assertTrue(resultados.getItems().isEmpty());
                assertTrue(escena.lookup("#verificar").isDisabled());
                auditor.limpiar();
            }
        });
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
