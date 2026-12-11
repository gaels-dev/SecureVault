package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.TipoAccion;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class ServicioSupervisorClienteTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void consultaListaDetalleYDescargaCifradosConFechasUtc() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            List<OrdenSupervisor> lista = servicio.listar(sesion);
            assertEquals(1, lista.size());
            assertEquals(51, lista.get(0).getId());
            assertEquals("125.50", lista.get(0).getMonto());
            assertEquals("PENDIENTE", lista.get(0).getEstado());
            assertNull(lista.get(0).getHashFirma());
            OrdenSupervisor orden = servicio.detalle(sesion, 51);
            assertEquals(8, orden.getSolicitanteId());
            assertTrue(orden.detalle().contains("125.50 MXN"));
            assertTrue(orden.getFechaTexto().contains("15:25:30"));
            assertNotNull(orden.getHashFirma());
            DocumentoOrden documento = orden.getDocumentos().get(0);
            assertEquals("documento-12.pdf", documento.getNombre());
            byte[] contenido = servicio.descargar(sesion, documento);
            assertArrayEquals(proxy.contenido, contenido);
            java.nio.file.Path destino = temporal.getRoot().toPath().resolve(documento.getNombre());
            documento.guardar(destino, contenido);
            assertArrayEquals(proxy.contenido, Files.readAllBytes(destino));
            assertArrayEquals(new byte[contenido.length], contenido);
            assertEquals(TipoAccion.DESCARGAR_DOCUMENTO, proxy.ultima.getAccion());
        }
    }

    @Test
    public void noDaPorValidaUnaFirmaAusenteNiUnaOrdenConIdentidadDistinta() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            proxy.omitirVerificacion = true;
            OperacionException error = assertThrows(OperacionException.class,
                    () -> servicio.detalle(sesion, 51));
            assertEquals("RESPUESTA_INVALIDA", error.getCodigo());
            proxy.omitirVerificacion = false;
            proxy.firmaValida = false;
            OrdenSupervisor orden = servicio.detalle(sesion, 51);
            assertNull(orden.getHashFirma());
            assertTrue(orden.getEstadoFirma().contains("Firma alterada"));
            proxy.cambiarIdentidad = true;
            assertThrows(OperacionException.class, () -> servicio.detalle(sesion, 51));
        }
    }

    @Test
    public void rechazaDescargaAlteradaAntesDeGuardar() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            DocumentoOrden documento = servicio.detalle(sesion, 51).getDocumentos().get(0);
            proxy.alterarDocumento = true;
            assertThrows(IOException.class, () -> servicio.descargar(sesion, documento));
            assertEquals(0, temporal.getRoot().list().length);
        }
    }

    @Test
    public void conservaLosErroresDeCoreYRechazaRolesOSesionesInvalidosAntesDeEnviar() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente operador = sesion(RolCliente.OPERADOR);
                SesionCliente supervisor = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            assertThrows(OperacionException.class, () -> servicio.listar(operador));
            assertNull(proxy.ultima);
            supervisor.close();
            assertThrows(OperacionException.class, () -> servicio.listar(supervisor));
            assertNull(proxy.ultima);
            try (SesionCliente vigente = sesion(RolCliente.SUPERVISOR)) {
                proxy.error = "TOKEN_REVOCADO";
                OperacionException error = assertThrows(OperacionException.class, () -> servicio.listar(vigente));
                assertTrue(error.esSesionInvalida());
            }
        }
    }

    @Test
    public void admiteConsultaSinOrdenes() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            proxy.vacia = true;
            assertTrue(proxy.servicio().listar(sesion).isEmpty());
        }
    }

    private SesionCliente sesion(RolCliente rol) throws OperacionException {
        SesionCliente sesion = new SesionCliente(ProxyAccesoPrueba.datosSesion("supervisor_prueba", rol));
        return sesion;
    }
}
