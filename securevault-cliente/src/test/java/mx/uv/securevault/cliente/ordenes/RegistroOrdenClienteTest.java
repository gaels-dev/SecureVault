package mx.uv.securevault.cliente.ordenes;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class RegistroOrdenClienteTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void registraFirmaYDocumentosPorElCanalCifradoConElIdRevisado() throws Exception {
        SolicitudOrden revisada = revisar(archivo());
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba();
                SesionCliente sesion = sesion(RolCliente.OPERADOR);
                SolicitudOrden preparada = preparar(revisada, proxy)) {
            assertEquals(501, proxy.servicio().registrar(sesion, preparada));
            assertEquals(revisada.getIdSolicitud(), proxy.getUltima().getIdSolicitud());
            assertEquals("125.50", proxy.getUltima().getDatos().get("monto").getAsString());
            assertTrue(proxy.getUltima().getDatos().has("token"));
            assertFalse(preparada.datosRegistro().has("token"));
            assertEquals(1, proxy.getRegistros());
        }
    }

    @Test
    public void reintentaLaSolicitudOriginalSiSePierdeLaRespuestaSinDuplicarRegistro() throws Exception {
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba();
                SesionCliente sesion = sesion(RolCliente.OPERADOR);
                SolicitudOrden preparada = preparar(revisar(archivo()), proxy)) {
            proxy.perderPrimeraRespuesta();
            String original = preparada.datosRegistro().toString();
            assertThrows(IOException.class, () -> proxy.servicio().registrar(sesion, preparada));
            assertTrue(preparada.estaFirmada());
            assertEquals(501, proxy.servicio().registrar(sesion, preparada));
            assertEquals(original, preparada.datosRegistro().toString());
            assertEquals(Arrays.asList(preparada.getIdSolicitud(), preparada.getIdSolicitud()), proxy.getIds());
            assertEquals(1, proxy.getRegistros());
        }
    }

    @Test
    public void conservaLaCopiaRevisadaAunqueElArchivoCambieAntesDeFirmar() throws Exception {
        File archivo = archivo();
        SolicitudOrden revisada = revisar(archivo);
        SolicitudOrden otraRevision = revisar(archivo);
        byte[] original = Files.readAllBytes(archivo.toPath());
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba();
                SesionCliente sesion = sesion(RolCliente.OPERADOR);
                SolicitudOrden preparada = preparar(revisada, proxy)) {
            Files.write(archivo.toPath(), "%PDF-alterado".getBytes(StandardCharsets.UTF_8));
            otraRevision.prepararFirma();
            otraRevision.establecerFirma(proxy.firmar(otraRevision.datosParaFirma()));
            assertArrayEquals(original, Base64.getDecoder().decode(
                    otraRevision.datosRegistro().getAsJsonArray("documentos").get(0).getAsString()));
            otraRevision.close();
            assertEquals(501, proxy.servicio().registrar(sesion, preparada));
            String documento = proxy.getUltima().getDatos().getAsJsonArray("documentos").get(0).getAsString();
            assertArrayEquals(original, Base64.getDecoder().decode(documento));
        }
    }

    @Test
    public void distingueRechazoDeFirmaSesionInvalidaYRespuestaSinConfirmacion() throws Exception {
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba();
                SesionCliente sesion = sesion(RolCliente.OPERADOR);
                SolicitudOrden preparada = preparar(revisar(archivo()), proxy)) {
            proxy.establecerError("FIRMA_INVALIDA");
            OperacionException firma = assertThrows(OperacionException.class,
                    () -> proxy.servicio().registrar(sesion, preparada));
            assertTrue(firma.requiereCorreccion());
            proxy.establecerError("TOKEN_REVOCADO");
            OperacionException token = assertThrows(OperacionException.class,
                    () -> proxy.servicio().registrar(sesion, preparada));
            assertTrue(token.esSesionInvalida());
            proxy.establecerError(null);
            proxy.devolverRespuestaInvalida();
            OperacionException respuesta = assertThrows(OperacionException.class,
                    () -> proxy.servicio().registrar(sesion, preparada));
            assertFalse(respuesta.requiereCorreccion());
            assertFalse(respuesta.esSesionInvalida());
        }
    }

    @Test
    public void noEnviaConOtroRolNiConUnaSesionCerrada() throws Exception {
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR);
                SolicitudOrden preparada = preparar(revisar(archivo()), proxy)) {
            OperacionException error = assertThrows(OperacionException.class,
                    () -> proxy.servicio().registrar(sesion, preparada));
            assertTrue(error.esSesionInvalida());
            sesion.close();
            assertThrows(OperacionException.class, () -> proxy.servicio().registrar(sesion, preparada));
            assertTrue(proxy.getIds().isEmpty());
        }
    }

    @Test
    public void descartarLaSolicitudLimpiaSusBuffersEImpideReutilizarla() throws Exception {
        try (ProxyRegistroPrueba proxy = new ProxyRegistroPrueba()) {
            SolicitudOrden preparada = preparar(revisar(archivo()), proxy);
            java.lang.reflect.Field campoDocs = SolicitudOrden.class.getDeclaredField("contenidos");
            campoDocs.setAccessible(true);
            java.util.List<?> documentos = (java.util.List<?>) campoDocs.get(preparada);
            byte[] contenido = (byte[]) documentos.get(0);
            java.lang.reflect.Field campoFirma = SolicitudOrden.class.getDeclaredField("firma");
            campoFirma.setAccessible(true);
            byte[] firma = (byte[]) campoFirma.get(preparada);
            preparada.close();
            assertArrayEquals(new byte[contenido.length], contenido);
            assertArrayEquals(new byte[firma.length], firma);
            assertThrows(IllegalStateException.class, preparada::datosRegistro);
            assertFalse(preparada.estaFirmada());
        }
    }

    private SolicitudOrden preparar(SolicitudOrden orden, ProxyRegistroPrueba proxy) throws IOException {
        orden.prepararFirma();
        SolicitudOrden preparada = orden;
        preparada.establecerFirma(proxy.firmar(preparada.datosParaFirma()));
        return preparada;
    }

    private SolicitudOrden revisar(File archivo) throws IOException {
        SolicitudOrden orden = new SolicitudOrden(65, new DatosOrden("125.50", "Persona", "Pago de prueba"),
                SolicitudOrden.leerDocumentos(Arrays.asList(archivo)));
        return orden;
    }

    private File archivo() throws IOException {
        File archivo = temporal.newFile("respaldo.pdf");
        Files.write(archivo.toPath(), "%PDF-1.4 prueba".getBytes(StandardCharsets.UTF_8));
        return archivo;
    }

    private SesionCliente sesion(RolCliente rol) throws Exception {
        SesionCliente sesion = new SesionCliente(ProxyAccesoPrueba.datosSesion("operador-prueba", rol));
        return sesion;
    }
}
