package mx.uv.securevault.cliente.ordenes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import mx.uv.securevault.cliente.auditoria.EventoAuditoria;
import mx.uv.securevault.cliente.auditoria.InformeIntegridad;
import mx.uv.securevault.cliente.auditoria.RegistroAuditoria;
import mx.uv.securevault.cliente.auditoria.ResultadoRegistro;
import mx.uv.securevault.common.seguridad.HashSHA256;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class PreparacionPerfilesTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void guardaDocumentoVerificadoYLimpiaLosBytesRecibidos() throws Exception {
        byte[] original = "%PDF-1.4 documento".getBytes(StandardCharsets.UTF_8);
        DocumentoOrden documento = documento(original);
        byte[] recibido = original.clone();
        Path destino = temporal.getRoot().toPath().resolve("respaldo.pdf");
        GuardarRespaldo.guardar(destino, documento, recibido);
        assertArrayEquals(original, Files.readAllBytes(destino));
        assertArrayEquals(new byte[recibido.length], recibido);
        assertEquals(1, temporal.getRoot().list().length);
    }

    @Test
    public void rechazaAlteracionesSinSobrescribirElDestinoYLimpiaAlFallar() throws Exception {
        byte[] original = "%PDF-1.4 documento".getBytes(StandardCharsets.UTF_8);
        DocumentoOrden documento = documento(original);
        Path destino = temporal.getRoot().toPath().resolve("respaldo.pdf");
        byte[] anterior = "Contenido previo".getBytes(StandardCharsets.UTF_8);
        Files.write(destino, anterior);
        byte[] alterado = original.clone();
        alterado[alterado.length - 1] ^= 1;
        assertThrows(IOException.class, () -> GuardarRespaldo.guardar(destino, documento, alterado));
        assertArrayEquals(anterior, Files.readAllBytes(destino));
        assertArrayEquals(new byte[alterado.length], alterado);
        byte[] recibido = original.clone();
        Path sinPermiso = destino.resolve("carpeta/inexistente.pdf");
        assertThrows(IOException.class, () -> GuardarRespaldo.guardar(sinPermiso, documento, recibido));
        assertArrayEquals(new byte[recibido.length], recibido);
        assertEquals(1, temporal.getRoot().list().length);
    }

    @Test
    public void noAceptaNombresConRutasNiFormatosQueSoloCoincidenPorHash() throws Exception {
        byte[] bytes = "contenido ajeno a PDF".getBytes(StandardCharsets.UTF_8);
        String hash = HashSHA256.calcularHex(bytes);
        assertThrows(IllegalArgumentException.class, () -> new DocumentoOrden(1, "../archivo.pdf", bytes.length, hash));
        DocumentoOrden documento = new DocumentoOrden(1, "archivo.pdf", bytes.length, hash);
        Path destino = temporal.getRoot().toPath().resolve("archivo.pdf");
        assertThrows(IOException.class, () -> GuardarRespaldo.guardar(destino, documento, bytes));
        assertFalse(Files.exists(destino));
        assertArrayEquals(new byte[bytes.length], bytes);
    }

    @Test
    public void preparaDecisionConHashDeFirmaYSinPermitirOrdenesPropiasONoVerificadas() {
        OrdenSupervisor orden = orden();
        assertThrows(IllegalArgumentException.class, () -> new DecisionOrden(orden, DecisionOrden.Tipo.APROBADA, 65));
        byte[] firmaOperador = new byte[]{1, 2, 3, 4};
        orden.establecerFirmaVerificada(firmaOperador);
        DecisionOrden decision = new DecisionOrden(orden, DecisionOrden.Tipo.APROBADA, 65);
        String cadena = new String(decision.datosParaFirma(), StandardCharsets.UTF_8);
        assertEquals("12|APROBADA|" + HashSHA256.calcularHex(firmaOperador)
                + "|65|" + decision.getFechaHora(), cadena);
        assertThrows(IllegalArgumentException.class, () -> new DecisionOrden(orden, DecisionOrden.Tipo.RECHAZADA, 10));
        orden.establecerFirmaInvalida("No coincide con los datos recibidos");
        assertNull(orden.getHashFirma());
        assertThrows(IllegalArgumentException.class, () -> new DecisionOrden(orden, DecisionOrden.Tipo.APROBADA, 65));
        orden.completar(new DatosOrden("1", "Ana", "Pago"), Instant.now(), "APROBADA");
        orden.establecerFirmaVerificada(firmaOperador);
        assertThrows(IllegalArgumentException.class, () -> new DecisionOrden(orden, DecisionOrden.Tipo.APROBADA, 65));
    }

    @Test
    public void informaResultadosIndividualesYNoDeclaraCorrectaUnaBitacoraVacia() {
        RegistroAuditoria primero = registro(1);
        RegistroAuditoria segundo = registro(3);
        ResultadoRegistro correcto = new ResultadoRegistro(primero, true, "");
        ResultadoRegistro alterado = new ResultadoRegistro(segundo, false, "Hash anterior distinto");
        InformeIntegridad informe = new InformeIntegridad(Arrays.asList(correcto, alterado), Instant.now());
        assertTrue(informe.tieneFallos());
        assertTrue(informe.resumen().contains("Con fallos: 1"));
        assertEquals("Sistema", primero.getUsuario());
        assertThrows(IllegalArgumentException.class,
                () -> new InformeIntegridad(Arrays.asList(alterado, correcto), Instant.now()));
        assertThrows(IllegalArgumentException.class, () -> new ResultadoRegistro(segundo, false, ""));
        InformeIntegridad vacio = new InformeIntegridad(Collections.emptyList(), Instant.now());
        assertTrue(vacio.resumen().contains("No había registros"));
        assertFalse(vacio.resumen().contains("Sin inconsistencias"));
    }

    public static OrdenSupervisor orden() {
        OrdenSupervisor orden = new OrdenSupervisor(12, 10, "operador-prueba");
        orden.completar(new DatosOrden("125.50", "Persona destinataria", "Pago de prueba"),
                Instant.parse("2026-12-10T18:00:00Z"), "PENDIENTE");
        return orden;
    }

    public static RegistroAuditoria registro(long id) {
        RegistroAuditoria registro = new RegistroAuditoria(id, Instant.parse("2026-12-10T18:00:00Z"),
                new EventoAuditoria("LOGIN", null, "Acceso registrado"));
        return registro;
    }

    private DocumentoOrden documento(byte[] bytes) {
        DocumentoOrden documento = new DocumentoOrden(1, "respaldo.pdf", bytes.length, HashSHA256.calcularHex(bytes));
        return documento;
    }
}
