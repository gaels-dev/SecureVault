package mx.uv.securevault.cliente.controlador;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Window;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.ordenes.ProxyRegistroPrueba;
import mx.uv.securevault.cliente.vista.DialogosCliente.Firmador;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class VistasRegistroOrdenTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();
    private ProxyRegistroPrueba proxy;
    private SesionCliente sesion;
    private FXMLOperadorController control;
    private Scene escena;
    private File respaldo;
    private boolean cancelarFirma;
    private final AtomicInteger firmas = new AtomicInteger();
    private final AtomicReference<String> invalidacion = new AtomicReference<>();

    @BeforeClass
    public static void iniciarJavaFx() {
        new JFXPanel();
        Platform.setImplicitExit(false);
    }

    @Before
    public void preparar() throws Exception {
        proxy = new ProxyRegistroPrueba();
        sesion = new SesionCliente(ProxyAccesoPrueba.datosSesion("operador-prueba", RolCliente.OPERADOR));
        respaldo = temporal.newFile("respaldo.pdf");
        Files.write(respaldo.toPath(), "%PDF-1.4 original".getBytes(StandardCharsets.UTF_8));
        ejecutarFx(this::crearVista);
        esperarLibre();
        ejecutarFx(new Runnable() {
            @Override public void run() { boton("#revisar-orden").fire(); }
        });
        esperarLibre();
    }

    @After
    public void terminar() throws Exception {
        if (control != null) { ejecutarFx(control::limpiar); }
        if (sesion != null) { sesion.close(); }
        if (proxy != null) { proxy.close(); }
    }

    private void crearVista() {
        try {
            FXMLLoader carga = new FXMLLoader(getClass().getResource("/vistas/FXMLOperador.fxml"));
            Parent contenido = carga.load();
            control = carga.getController();
            control.configurarSesion(sesion, new Runnable() {
                @Override public void run() { fail("No debe cerrar sesión durante la prueba"); }
            }, new Consumer<String>() {
                @Override public void accept(String mensaje) {
                    invalidacion.set(mensaje);
                    sesion.close();
                    control.limpiar();
                }
            });
            control.configurarRegistro(proxy.servicio(), crearFirmador());
            escena = new Scene(contenido);
            contenido.applyCss();
            ((TextField) escena.lookup("#monto")).setText("125.50");
            ((TextField) escena.lookup("#beneficiario")).setText("Persona destinataria");
            ((TextArea) escena.lookup("#descripcion")).setText("Pago de prueba");
            control.agregarArchivos(Arrays.asList(respaldo));
        } catch (Exception ex) { throw new AssertionError(ex); }
    }

    private Firmador crearFirmador() {
        Firmador firmador = new Firmador() {
            @Override
            public Optional<byte[]> firmar(Window propietario, String usuario, byte[] datos) {
                assertTrue(control.estaOcupado());
                assertEquals("operador-prueba", usuario);
                firmas.incrementAndGet();
                Optional<byte[]> resultado = Optional.empty();
                if (!cancelarFirma) { resultado = Optional.of(proxy.firmar(datos)); }
                return resultado;
            }
        };
        return firmador;
    }

    @Test
    public void firmaEnviaYMuestraConfirmacionAntesDeLimpiarElFormulario() throws Exception {
        enviar();
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(estado().contains("Número de orden: 501"));
                assertEquals("", ((TextField) escena.lookup("#monto")).getText());
                assertTrue(boton("#agregar-pendiente").isDisabled());
            }
        });
        assertEquals(1, firmas.get());
        assertEquals(1, proxy.getRegistros());
    }

    @Test
    public void cancelarFirmaConservaFormularioSinEnviar() throws Exception {
        cancelarFirma = true;
        enviar();
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(estado().contains("Firma cancelada"));
                assertEquals("125.50", ((TextField) escena.lookup("#monto")).getText());
                assertFalse(boton("#agregar-pendiente").isDisabled());
            }
        });
        assertTrue(proxy.getIds().isEmpty());
        cancelarFirma = false;
        enviar();
        assertEquals(1, proxy.getRegistros());
    }

    @Test
    public void respuestaPerdidaPermiteReintentarSinFirmarOtraVezNiReleerArchivos() throws Exception {
        proxy.perderPrimeraRespuesta();
        enviar();
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(estado().contains("No se pudo confirmar"));
                assertTrue(escena.lookup("#monto").isDisabled());
                assertEquals("Reintentar envío", boton("#agregar-pendiente").getText());
            }
        });
        Files.write(respaldo.toPath(), "%PDF-cambio posterior".getBytes(StandardCharsets.UTF_8));
        enviar();
        assertEquals(1, firmas.get());
        assertEquals(1, proxy.getRegistros());
        assertEquals(2, proxy.getIds().size());
        assertEquals(proxy.getIds().get(0), proxy.getIds().get(1));
    }

    @Test
    public void firmaRechazadaConservaDatosYPideUnaNuevaRevision() throws Exception {
        proxy.establecerError("FIRMA_INVALIDA");
        enviar();
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(estado().contains("FIRMA_INVALIDA"));
                assertFalse(escena.lookup("#monto").isDisabled());
                assertEquals("125.50", ((TextField) escena.lookup("#monto")).getText());
                assertTrue(boton("#agregar-pendiente").isDisabled());
                boton("#revisar-orden").fire();
            }
        });
        esperarLibre();
        proxy.establecerError(null);
        enviar();
        assertEquals(2, firmas.get());
        assertNotEquals(proxy.getIds().get(0), proxy.getIds().get(1));
    }

    @Test
    public void documentoAlteradoAntesDeFirmarNoAbreFirmaNiEnvia() throws Exception {
        Files.write(respaldo.toPath(), "%PDF-alterado".getBytes(StandardCharsets.UTF_8));
        enviar();
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertTrue(estado().contains("cambió desde la revisión"));
                assertEquals("125.50", ((TextField) escena.lookup("#monto")).getText());
            }
        });
        assertEquals(0, firmas.get());
        assertTrue(proxy.getIds().isEmpty());
    }

    @Test
    public void tokenRevocadoDevuelveAlFlujoDeAccesoYLimpiaLaSesion() throws Exception {
        proxy.establecerError("TOKEN_REVOCADO");
        enviar();
        assertNotNull(invalidacion.get());
        assertTrue(sesion.expirada());
        assertEquals(0, proxy.getRegistros());
    }

    private void enviar() throws Exception {
        ejecutarFx(new Runnable() {
            @Override public void run() {
                assertFalse(boton("#agregar-pendiente").isDisabled());
                boton("#agregar-pendiente").fire();
            }
        });
        esperarLibre();
    }

    private String estado() {
        String texto = ((Label) escena.lookup("#estado")).getText();
        return texto;
    }

    private Button boton(String id) {
        Button boton = (Button) escena.lookup(id);
        return boton;
    }

    private void esperarLibre() throws Exception {
        AtomicBoolean libre = new AtomicBoolean();
        for (int intento = 0; intento < 400; intento++) {
            ejecutarFx(new Runnable() {
                @Override public void run() { libre.set(!control.estaOcupado()); }
            });
            if (libre.get()) { return; }
            Thread.sleep(25);
        }
        fail("La operación no terminó");
    }

    private static void ejecutarFx(Runnable accion) throws Exception {
        CountDownLatch listo = new CountDownLatch(1);
        AtomicReference<Throwable> fallo = new AtomicReference<>();
        Platform.runLater(new Runnable() {
            @Override public void run() {
                try { accion.run(); } catch (Throwable ex) { fallo.set(ex); }
                finally { listo.countDown(); }
            }
        });
        assertTrue(listo.await(10, TimeUnit.SECONDS));
        if (fallo.get() != null) { throw new AssertionError(fallo.get()); }
    }
}
