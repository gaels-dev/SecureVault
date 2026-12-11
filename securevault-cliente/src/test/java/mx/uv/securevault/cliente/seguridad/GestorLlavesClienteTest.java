package mx.uv.securevault.cliente.seguridad;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.FirmaDigital;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class GestorLlavesClienteTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void firmaConLaLlaveCifradaDelUsuarioYLimpiaLaContrasenia() throws Exception {
        KeyPair llaves = CifradorRSA.generarParLlaves();
        Path archivo = escribirLlave(llaves);
        GestorLlavesCliente gestor = new GestorLlavesCliente(archivo);
        char[] contrasenia = "ProteccionDePrueba-2026".toCharArray();
        byte[] datos = "65|125.50|Persona|Pago".getBytes(StandardCharsets.UTF_8);
        byte[] firma = gestor.firmar("operador_prueba", contrasenia, datos);
        assertTrue(FirmaDigital.verificar(datos, firma, llaves.getPublic()));
        assertArrayEquals(new char[contrasenia.length], contrasenia);
        char[] incorrecta = "NoEsLaContrasenia".toCharArray();
        assertThrows(GeneralSecurityException.class, () -> gestor.firmar("operador_prueba", incorrecta, datos));
        assertArrayEquals(new char[incorrecta.length], incorrecta);
    }

    @Test
    public void entradaAusenteLimpiaLaContraseniaSinFirmar() throws Exception {
        Path archivo = temporal.newFile("llaves-usuarios.properties").toPath();
        GestorLlavesCliente gestor = new GestorLlavesCliente(archivo);
        char[] contrasenia = "ProteccionDePrueba-2026".toCharArray();
        assertThrows(IOException.class, () -> gestor.firmar("ausente", contrasenia, new byte[]{1}));
        assertArrayEquals(new char[contrasenia.length], contrasenia);
    }

    private Path escribirLlave(KeyPair llaves) throws Exception {
        char[] contrasenia = "ProteccionDePrueba-2026".toCharArray();
        byte[] privada = llaves.getPrivate().getEncoded();
        try {
            String cifrada = ProtectorLlavePrivada.cifrar(privada, contrasenia, "operador_prueba");
            Path archivo = temporal.newFile("llaves-usuarios.properties").toPath();
            Files.write(archivo, ("usuario.operador_prueba.rsa.privada.cifrada=" + cifrada + "\n")
                    .getBytes(StandardCharsets.US_ASCII));
            return archivo;
        } finally {
            Memoria.limpiar(contrasenia);
            Memoria.limpiar(privada);
        }
    }
}
