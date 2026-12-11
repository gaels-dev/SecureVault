package mx.uv.securevault.cliente.ordenes;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import mx.uv.securevault.common.seguridad.FirmaDigital;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class OrdenOperadorTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void normalizaMontoYValidaLimitesYTextos() {
        assertEquals("0.01", new DatosOrden("0,01", " Ana ", " Pago ").getMonto());
        assertEquals("1000000.00", new DatosOrden("1000000", "Ana", "Pago").getMonto());
        assertEquals("Ana", new DatosOrden("2.5", " Ana ", "Pago").getBeneficiario());
        for (String monto : new String[]{"0", "0.00", "-1", "1000000.01", "1.001", "1e2", "NaN", ""}) {
            assertThrows(IllegalArgumentException.class, () -> new DatosOrden(monto, "Ana", "Pago"));
        }
        for (String texto : new String[]{"a|b", "a\nb", "a\rb", "a\tb"}) {
            assertThrows(IllegalArgumentException.class, () -> new DatosOrden("1", texto, "Pago"));
        }
        assertThrows(IllegalArgumentException.class, () -> new DatosOrden("1", "ab", "Pago"));
        assertThrows(IllegalArgumentException.class, () -> new DatosOrden("1", "Ana", " "));
        assertThrows(IllegalArgumentException.class, () -> new DatosOrden("1", repetir(101), "Pago"));
        assertThrows(IllegalArgumentException.class, () -> new DatosOrden("1", "Ana", repetir(501)));
    }

    @Test
    public void admiteLosCuatroFormatosYCompruebaExtensionYCabecera() throws Exception {
        File pdf = archivo("uno.PDF", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        File jpg = archivo("dos.jpg", new byte[]{(byte) 255, (byte) 216, (byte) 255, 1});
        File jpeg = archivo("tres.jpeg", new byte[]{(byte) 255, (byte) 216, (byte) 255, 2});
        File png = archivo("cuatro.png", new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10});
        assertEquals(4, SolicitudOrden.leerDocumentos(Arrays.asList(pdf, jpg, jpeg, png)).size());
        File falso = archivo("falso.pdf", "otro contenido".getBytes(StandardCharsets.UTF_8));
        File extension = archivo("documento.txt", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        File cruzado = archivo("imagen.png", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
        File vacio = archivo("vacio.pdf", new byte[0]);
        for (File invalido : Arrays.asList(falso, extension, cruzado, vacio)) {
            assertThrows(IOException.class, () -> DocumentoRespaldo.leer(invalido.toPath()));
        }
    }

    @Test
    public void limitaCantidadTamanioDuplicadosYArchivosInaccesibles() throws Exception {
        byte[] contenido = new byte[DocumentoRespaldo.MAXIMO_BYTES];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, contenido, 0, 5);
        File limite = archivo("limite.pdf", contenido);
        DocumentoRespaldo.leer(limite.toPath());
        File grande = archivo("grande.pdf", Arrays.copyOf(contenido, contenido.length + 1));
        assertThrows(IOException.class, () -> DocumentoRespaldo.leer(grande.toPath()));
        assertThrows(IllegalArgumentException.class, () -> SolicitudOrden.leerDocumentos(Collections.emptyList()));
        assertThrows(IllegalArgumentException.class, () -> SolicitudOrden.leerDocumentos(Arrays.asList(limite, limite)));
        List<File> seis = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            seis.add(archivo("respaldo" + i + ".pdf", "%PDF-".getBytes(StandardCharsets.US_ASCII)));
        }
        assertEquals(5, SolicitudOrden.leerDocumentos(seis.subList(0, 5)).size());
        assertThrows(IllegalArgumentException.class, () -> SolicitudOrden.leerDocumentos(seis));
        assertThrows(IOException.class, () -> DocumentoRespaldo.leer(temporal.getRoot().toPath()));
        Files.delete(limite.toPath());
        assertThrows(IOException.class, () -> DocumentoRespaldo.leer(limite.toPath()));
    }

    @Test
    public void firmaCadenaAcordadaConIdRealFechaUtcYHashesEnOrden() throws Exception {
        File primero = archivo("primero.pdf", "%PDF-primero".getBytes(StandardCharsets.UTF_8));
        File segundo = archivo("segundo.pdf", "%PDF-segundo".getBytes(StandardCharsets.UTF_8));
        DatosOrden datos = new DatosOrden("12.3", " María ", " Ruta C:\\pago ");
        SolicitudOrden orden = new SolicitudOrden(65, datos,
                SolicitudOrden.leerDocumentos(Arrays.asList(primero, segundo)));
        assertTrue(orden.getFechaHora().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}"));
        String esperado = "65|12.30|María|Ruta C:\\pago|" + orden.getFechaHora()
                + "|" + hash(primero) + "," + hash(segundo);
        byte[] cadena = orden.datosParaFirma();
        assertEquals(esperado, new String(cadena, StandardCharsets.UTF_8));
        KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
        generador.initialize(2048);
        KeyPair llaves = generador.generateKeyPair();
        byte[] firma = FirmaDigital.firmar(cadena, llaves.getPrivate());
        assertTrue(FirmaDigital.verificar(cadena, firma, llaves.getPublic()));
        cadena[0] ^= 1;
        assertFalse(FirmaDigital.verificar(cadena, firma, llaves.getPublic()));
        assertTrue(orden.resumen().contains("todavía no se ha enviado"));
        assertNotNull(java.util.UUID.fromString(orden.getIdSolicitud()));
    }

    private File archivo(String nombre, byte[] contenido) throws IOException {
        File archivo = temporal.newFile(nombre);
        Files.write(archivo.toPath(), contenido);
        return archivo;
    }

    private String hash(File archivo) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(archivo.toPath()));
        StringBuilder texto = new StringBuilder();
        for (byte valor : digest) {
            texto.append(String.format("%02x", valor & 255));
        }
        String hash = texto.toString();
        return hash;
    }

    private String repetir(int cantidad) {
        char[] caracteres = new char[cantidad];
        Arrays.fill(caracteres, 'a');
        String texto = new String(caracteres);
        return texto;
    }
}
