package mx.uv.securevault.cliente.auditoria;

import java.util.List;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.TipoAccion;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class ServicioAuditoriaClienteTest {
    @Test
    public void consultaBitacoraCifradaConIdLargoYUsuarioDeSistema() throws Exception {
        try (ProxyAuditoriaPrueba proxy = new ProxyAuditoriaPrueba();
                SesionCliente sesion = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
            proxy.idRegistro = 2147483650L;
            List<RegistroAuditoria> registros = proxy.servicio().consultar(sesion);
            assertEquals(1, registros.size());
            assertEquals(proxy.idRegistro, registros.get(0).getId());
            assertEquals("Sistema", registros.get(0).getUsuario());
            assertTrue(registros.get(0).getFecha().contains("18:25:30"));
            assertTrue(registros.get(0).detalleCompleto().contains("Detalle completo"));
            assertEquals(TipoAccion.CONSULTAR_BITACORA, proxy.ultima.getAccion());
            assertTrue(proxy.ultima.getDatos().has("token"));
        }
    }

    @Test
    public void recibeLosDosTiposDeResultadoSinConfundirSusIdentificadores() throws Exception {
        try (ProxyAuditoriaPrueba proxy = new ProxyAuditoriaPrueba();
                SesionCliente sesion = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
            proxy.ordenAlterada = true;
            List<ResultadoRegistro> resultados = proxy.servicio().ejecutar(sesion);
            assertEquals(2, resultados.size());
            assertEquals(resultados.get(0).getId(), resultados.get(1).getId());
            assertEquals("Bitácora", resultados.get(0).getOrigen());
            assertEquals("Orden", resultados.get(1).getOrigen());
            assertTrue(resultados.get(0).isCorrecto());
            assertFalse(resultados.get(1).isCorrecto());
            assertEquals("No aplica", resultados.get(1).getFecha());
            assertTrue(resultados.get(1).detalleCompleto().contains("firma del autorizador"));
            proxy.alterado = true;
            assertTrue(proxy.servicio().ejecutar(sesion).get(0).getMotivo().contains("Cadena rota"));
        }
    }

    @Test
    public void rechazaRespuestasIncompletasDuplicadasOConTiposInvalidos() throws Exception {
        try (ProxyAuditoriaPrueba proxy = new ProxyAuditoriaPrueba();
                SesionCliente sesion = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
            ServicioAuditoriaCliente servicio = proxy.servicio();
            proxy.omitirOrdenes = true;
            assertThrows(OperacionException.class, () -> servicio.ejecutar(sesion));
            proxy.omitirOrdenes = false;
            proxy.duplicarIds = true;
            assertThrows(OperacionException.class, () -> servicio.consultar(sesion));
            assertThrows(OperacionException.class, () -> servicio.ejecutar(sesion));
            proxy.duplicarIds = false;
            proxy.booleanoInvalido = true;
            assertThrows(OperacionException.class, () -> servicio.ejecutar(sesion));
            proxy.booleanoInvalido = false;
            proxy.fechaInvalida = true;
            assertThrows(OperacionException.class, () -> servicio.consultar(sesion));
        }
    }

    @Test
    public void bloqueaOtroRolOSesionCerradaYConservaElErrorDeCore() throws Exception {
        try (ProxyAuditoriaPrueba proxy = new ProxyAuditoriaPrueba();
                SesionCliente operador = sesion(RolCliente.OPERADOR);
                SesionCliente auditor = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
            ServicioAuditoriaCliente servicio = proxy.servicio();
            assertThrows(OperacionException.class, () -> servicio.consultar(operador));
            assertThrows(OperacionException.class, () -> servicio.ejecutar(operador));
            assertNull(proxy.ultima);
            auditor.close();
            assertThrows(OperacionException.class, () -> servicio.ejecutar(auditor));
            assertNull(proxy.ultima);
            try (SesionCliente vigente = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
                proxy.errorVerificacion = "TOKEN_REVOCADO";
                OperacionException error = assertThrows(OperacionException.class, () -> servicio.ejecutar(vigente));
                assertTrue(error.esSesionInvalida());
            }
        }
    }

    @Test
    public void admiteBitacoraYVerificacionSinResultados() throws Exception {
        try (ProxyAuditoriaPrueba proxy = new ProxyAuditoriaPrueba();
                SesionCliente sesion = sesion(RolCliente.OFICIAL_SEGURIDAD)) {
            proxy.vacia = true;
            assertTrue(proxy.servicio().consultar(sesion).isEmpty());
            assertTrue(proxy.servicio().ejecutar(sesion).isEmpty());
        }
    }

    private SesionCliente sesion(RolCliente rol) throws OperacionException {
        SesionCliente sesion = new SesionCliente(ProxyAccesoPrueba.datosSesion("auditor_prueba", rol));
        return sesion;
    }
}
