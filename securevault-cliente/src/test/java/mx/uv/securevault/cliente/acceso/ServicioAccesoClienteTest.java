package mx.uv.securevault.cliente.acceso;

import java.io.IOException;
import mx.uv.securevault.cliente.util.OperacionException;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class ServicioAccesoClienteTest {
    private static ProxyAccesoPrueba proxy;

    @BeforeClass
    public static void iniciar() throws Exception {
        proxy = new ProxyAccesoPrueba();
    }

    @AfterClass
    public static void detener() throws Exception {
        proxy.close();
    }

    @Test
    public void autenticaYRevocaConDatosDelServidor() throws Exception {
        ServicioAccesoCliente servicio = proxy.servicio();
        char[] clave = ProxyAccesoPrueba.CONTRASENIA.toCharArray();
        IntentoMfa intento = servicio.iniciar("persona-prueba", clave);
        assertArrayEquals(new char[clave.length], clave);
        assertEquals("p***@ejemplo.test", intento.getCorreoOculto());
        char[] codigo = "482913".toCharArray();
        SesionCliente sesion = servicio.verificar(intento, codigo);
        assertArrayEquals(new char[6], codigo);
        assertEquals(65, sesion.getIdUsuario());
        assertEquals("persona-prueba", sesion.getUsuario());
        assertEquals(RolCliente.SUPERVISOR, sesion.getRol());
        assertFalse(sesion.expirada());
        assertEquals("Sesión cerrada.", servicio.cerrar(sesion));
        assertTrue(sesion.expirada());
        assertArrayEquals(new char[sesion.copiarToken().length], sesion.copiarToken());
    }

    @Test
    public void conservaElIntentoTrasUnCodigoIncorrecto() throws Exception {
        ServicioAccesoCliente servicio = proxy.servicio();
        try (IntentoMfa intento = servicio.iniciar("persona-prueba", ProxyAccesoPrueba.CONTRASENIA.toCharArray())) {
            char[] incorrecto = "000000".toCharArray();
            try {
                servicio.verificar(intento, incorrecto);
                fail("Debió rechazar el código");
            } catch (OperacionException ex) {
                assertEquals("CODIGO_INVALIDO", ex.getCodigo());
                assertTrue(ex.getMessage().contains("2"));
            }
            assertArrayEquals(new char[6], incorrecto);
            assertEquals("Sesión cerrada.", servicio.cerrar(servicio.verificar(intento, "482913".toCharArray())));
        }
    }

    @Test
    public void comunicaCuentaBloqueadaYSolicitudExpirada() throws Exception {
        ServicioAccesoCliente servicio = proxy.servicio();
        try {
            servicio.iniciar("bloqueado", ProxyAccesoPrueba.CONTRASENIA.toCharArray());
            fail("Debió informar el bloqueo");
        } catch (OperacionException ex) {
            assertEquals("CUENTA_BLOQUEADA", ex.getCodigo());
        }
        try (IntentoMfa intento = servicio.iniciar("agotado", ProxyAccesoPrueba.CONTRASENIA.toCharArray())) {
            try {
                servicio.verificar(intento, "482913".toCharArray());
                fail("Debió informar la expiración");
            } catch (OperacionException ex) {
                assertEquals("CODIGO_EXPIRADO", ex.getCodigo());
            }
        }
    }

    @Test
    public void rechazaRespuestaIncompletaYRolDesconocido() throws Exception {
        ServicioAccesoCliente servicio = proxy.servicio();
        try {
            servicio.iniciar("malformado", ProxyAccesoPrueba.CONTRASENIA.toCharArray());
            fail("Debió rechazar la respuesta incompleta");
        } catch (OperacionException ex) {
            assertEquals("RESPUESTA_INVALIDA", ex.getCodigo());
        }
        try (IntentoMfa intento = servicio.iniciar("rol-desconocido", ProxyAccesoPrueba.CONTRASENIA.toCharArray())) {
            try {
                servicio.verificar(intento, "482913".toCharArray());
                fail("Debió rechazar el rol");
            } catch (OperacionException ex) {
                assertEquals("RESPUESTA_INVALIDA", ex.getCodigo());
            }
        }
    }

    @Test
    public void terminaLocalmenteAunqueCoreNoConfirmeElCierre() throws Exception {
        ServicioAccesoCliente servicio = proxy.servicio();
        IntentoMfa intento = servicio.iniciar("fallo-cierre", ProxyAccesoPrueba.CONTRASENIA.toCharArray());
        SesionCliente sesion = servicio.verificar(intento, "482913".toCharArray());
        assertTrue(servicio.cerrar(sesion).contains("no se pudo confirmar"));
        assertTrue(sesion.expirada());
        assertArrayEquals(new char[sesion.copiarToken().length], sesion.copiarToken());
    }

    @Test
    public void limpiaLaContraseniaSiSePierdeLaRespuesta() throws Exception {
        char[] clave = ProxyAccesoPrueba.CONTRASENIA.toCharArray();
        try {
            proxy.servicio().iniciar("sin-respuesta", clave);
            fail("Debió fallar la comunicación");
        } catch (IOException esperado) {
            assertNotNull(esperado);
        }
        assertArrayEquals(new char[clave.length], clave);
    }
}
