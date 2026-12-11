package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.acceso.IntentoMfa;
import mx.uv.securevault.common.seguridad.Memoria;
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

    @Test
    public void apruebaYRechazaConMfaFirmaYContratoDeCorePorCanalCifrado() throws Exception {
        for (OrdenSupervisor.TipoDecision tipo : OrdenSupervisor.TipoDecision.values()) {
            try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                    SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
                ServicioSupervisorCliente servicio = proxy.servicio();
                OrdenSupervisor orden = servicio.detalle(sesion, 51);
                try (IntentoMfa intento = servicio.solicitarMfa(sesion, orden, tipo)) {
                    firmar(proxy, orden, tipo);
                    char[] codigo = new char[]{'4', '8', '2', '9', '1', '3'};
                    assertEquals(tipo.name(), servicio.resolver(sesion, orden, intento, codigo));
                    assertArrayEquals(new char[6], codigo);
                    assertEquals(0, intento.segundosRestantes());
                    assertEquals(tipo.name(), proxy.estadoOrden);
                    assertEquals(1, proxy.codigosEnviados);
                    assertEquals(1, proxy.decisionesRecibidas);
                } finally {
                    orden.limpiarDecision();
                }
            }
        }
    }

    @Test
    public void permiteCorregirPinSinSolicitarOtroCodigoNiCambiarLaFirma() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            OrdenSupervisor orden = servicio.detalle(sesion, 51);
            try (IntentoMfa intento = servicio.solicitarMfa(sesion, orden, OrdenSupervisor.TipoDecision.APROBADA)) {
                firmar(proxy, orden, OrdenSupervisor.TipoDecision.APROBADA);
                char[] incorrecto = new char[]{'0', '0', '0', '0', '0', '0'};
                OperacionException error = assertThrows(OperacionException.class,
                        () -> servicio.resolver(sesion, orden, intento, incorrecto));
                assertEquals("CODIGO_INVALIDO", error.getCodigo());
                assertArrayEquals(new char[6], incorrecto);
                assertTrue(orden.tieneFirmaDecision());
                assertEquals("APROBADA", servicio.resolver(sesion, orden, intento,
                        new char[]{'4', '8', '2', '9', '1', '3'}));
                assertEquals(1, proxy.codigosEnviados);
            } finally {
                orden.limpiarDecision();
            }
        }
    }

    @Test
    public void respuestaPerdidaOIncompatibleNoSePresentaComoDecisionConfirmada() throws Exception {
        for (boolean perder : new boolean[]{true, false}) {
            try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                    SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
                ServicioSupervisorCliente servicio = proxy.servicio();
                OrdenSupervisor orden = servicio.detalle(sesion, 51);
                try (IntentoMfa intento = servicio.solicitarMfa(sesion, orden, OrdenSupervisor.TipoDecision.APROBADA)) {
                    firmar(proxy, orden, OrdenSupervisor.TipoDecision.APROBADA);
                    proxy.perderRespuestaDecision = perder;
                    proxy.respuestaDecisionInvalida = !perder;
                    char[] codigo = new char[]{'4', '8', '2', '9', '1', '3'};
                    if (perder) {
                        assertThrows(IOException.class, () -> servicio.resolver(sesion, orden, intento, codigo));
                    } else {
                        OperacionException error = assertThrows(OperacionException.class,
                                () -> servicio.resolver(sesion, orden, intento, codigo));
                        assertEquals("RESPUESTA_INVALIDA", error.getCodigo());
                    }
                    assertArrayEquals(new char[6], codigo);
                    assertEquals("PENDIENTE", orden.getEstado());
                    assertEquals("APROBADA", servicio.detalle(sesion, 51).getEstado());
                    assertEquals(1, proxy.decisionesRecibidas);
                } finally {
                    orden.limpiarDecision();
                }
            }
        }
    }

    @Test
    public void bloqueaOrdenPropiaYFirmaInvalidaAntesDeSolicitarMfa() throws Exception {
        try (ProxySupervisorPrueba proxy = new ProxySupervisorPrueba();
                SesionCliente sesion = sesion(RolCliente.SUPERVISOR)) {
            ServicioSupervisorCliente servicio = proxy.servicio();
            proxy.operadorId = sesion.getIdUsuario();
            OrdenSupervisor propia = servicio.detalle(sesion, 51);
            OperacionException error = assertThrows(OperacionException.class,
                    () -> servicio.solicitarMfa(sesion, propia, OrdenSupervisor.TipoDecision.APROBADA));
            assertEquals("MISMO_USUARIO", error.getCodigo());
            proxy.operadorId = 8;
            proxy.firmaValida = false;
            OrdenSupervisor alterada = servicio.detalle(sesion, 51);
            assertThrows(OperacionException.class,
                    () -> servicio.solicitarMfa(sesion, alterada, OrdenSupervisor.TipoDecision.RECHAZADA));
            assertEquals(0, proxy.codigosEnviados);
        }
    }

    private void firmar(ProxySupervisorPrueba proxy, OrdenSupervisor orden, OrdenSupervisor.TipoDecision tipo) {
        byte[] datos = orden.prepararDecision(tipo, 65);
        byte[] firma = proxy.firmar(datos);
        try {
            orden.establecerFirmaDecision(firma);
        } finally {
            Memoria.limpiar(datos);
            Memoria.limpiar(firma);
        }
    }
}
