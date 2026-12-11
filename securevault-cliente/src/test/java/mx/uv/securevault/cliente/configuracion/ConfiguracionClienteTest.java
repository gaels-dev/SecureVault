package mx.uv.securevault.cliente.configuracion;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import mx.uv.securevault.cliente.acceso.IntentoMfa;
import mx.uv.securevault.cliente.acceso.ProxyAccesoPrueba;
import mx.uv.securevault.cliente.acceso.ServicioAccesoCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/**
 *
 * @author gaels
 */
public class ConfiguracionClienteTest {
    @Rule public TemporaryFolder temporal = new TemporaryFolder();

    @Test
    public void resuelveRutasDesdeLaConfiguracionYAdmiteRutasAbsolutas() throws Exception {
        Path archivo = escribir("proxy.host=100.64.0.10\nproxy.puerto=6060\n"
                + "proxy.llave.publica=llaves públicas/proxy.pem\nusuario.llaves=usuarios.properties\n");
        ConfiguracionCliente configuracion = ConfiguracionCliente.cargar(archivo);
        assertEquals("100.64.0.10", configuracion.getHost());
        assertEquals(6060, configuracion.getPuerto());
        assertEquals(archivo.getParent().resolve("llaves públicas/proxy.pem"), configuracion.getPublicaProxy());
        assertEquals(archivo.getParent().resolve("usuarios.properties"), configuracion.getLlavesUsuarios());
        Path absoluta = temporal.getRoot().toPath().resolve("absoluta.pem");
        String ruta = absoluta.toString().replace('\\', '/');
        archivo = escribir("proxy.host=localhost\nproxy.puerto=5050\nproxy.llave.publica="
                + ruta + "\nusuario.llaves=usuarios.properties\n");
        assertEquals(absoluta, ConfiguracionCliente.cargar(archivo).getPublicaProxy());
    }

    @Test
    public void rechazaConfiguracionInvalidaSinUsarSilenciosamenteOtroArchivo() throws Exception {
        String base = "proxy.host=localhost\nproxy.puerto=5050\nproxy.llave.publica=proxy.pem\nusuario.llaves=usuarios.properties\n";
        for (String puerto : new String[]{"0", "65536", "abc", "-1"}) {
            Path archivo = escribir(base.replace("5050", puerto));
            assertThrows(IllegalArgumentException.class, () -> ConfiguracionCliente.cargar(archivo));
        }
        for (String host : new String[]{"", "http://localhost", "localhost/ruta"}) {
            Path archivo = escribir(base.replace("localhost", host));
            assertThrows(IllegalArgumentException.class, () -> ConfiguracionCliente.cargar(archivo));
        }
        Path incompleto = escribir("proxy.host=localhost\n");
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionCliente.cargar(incompleto));
        assertThrows(IOException.class, () -> ConfiguracionCliente.cargar(temporal.getRoot().toPath().resolve("ausente")));
        ConfiguracionCliente sinLlave = ConfiguracionCliente.cargar(escribir(base));
        assertThrows(IOException.class, sinLlave::crearConexion);
    }

    @Test
    public void usaHostPuertoYLlaveDelArchivoParaElCanalCifrado() throws Exception {
        try (ProxyAccesoPrueba proxy = new ProxyAccesoPrueba()) {
            proxy.guardarPublica(temporal.getRoot().toPath().resolve("proxy.pem"));
            Path archivo = escribir("proxy.host=127.0.0.1\nproxy.puerto=" + proxy.getPuerto()
                    + "\nproxy.llave.publica=proxy.pem\nusuario.llaves=usuarios.properties\n");
            ServicioAccesoCliente servicio = new ServicioAccesoCliente(ConfiguracionCliente.cargar(archivo).crearConexion());
            try (IntentoMfa intento = servicio.iniciar("persona-configurada", ProxyAccesoPrueba.CONTRASENIA.toCharArray());
                    SesionCliente sesion = servicio.verificar(intento, new char[]{'4','8','2','9','1','3'})) {
                assertEquals("persona-configurada", sesion.getUsuario());
                assertEquals("Sesión cerrada.", servicio.cerrar(sesion));
            }
        }
    }

    @Test
    public void cargaLaPropuestaDesdeRaizOModuloSinValoresDeConexionFijos() throws Exception {
        Path raiz = temporal.getRoot().toPath();
        Path modulo = Files.createDirectory(raiz.resolve("securevault-cliente"));
        Path carpeta = Files.createDirectories(raiz.resolve("local/config"));
        Path archivo = carpeta.resolve("cliente.properties");
        String contenido = "proxy.host=192.168.1.20\nproxy.puerto=6060\n"
                + "proxy.llave.publica=../proxy/proxy-publica.pem\n"
                + "usuario.llaves=../usuarios-generados/llaves-usuarios.properties\n";
        Files.write(archivo, contenido.getBytes(StandardCharsets.UTF_8));
        for (Path directorio : new Path[]{raiz, modulo}) {
            ConfiguracionCliente configuracion = ConfiguracionCliente.cargarDesdeDirectorio(directorio);
            assertEquals("192.168.1.20", configuracion.getHost());
            assertEquals(6060, configuracion.getPuerto());
            assertEquals(raiz.resolve("local/proxy/proxy-publica.pem"), configuracion.getPublicaProxy());
            assertEquals(raiz.resolve("local/usuarios-generados/llaves-usuarios.properties"),
                    configuracion.getLlavesUsuarios());
        }
    }

    @Test
    public void noSustituyeConfiguracionAusenteOIncompletaPorValoresInternos() throws Exception {
        Path raiz = temporal.getRoot().toPath();
        assertThrows(IOException.class, () -> ConfiguracionCliente.cargarDesdeDirectorio(raiz));
        String completo = "proxy.host=localhost\nproxy.puerto=5050\n"
                + "proxy.llave.publica=proxy.pem\nusuario.llaves=llaves-usuarios.properties\n";
        for (String clave : new String[]{"proxy.host", "proxy.puerto", "proxy.llave.publica", "usuario.llaves"}) {
            String incompleto = completo.replaceAll("(?m)^" + java.util.regex.Pattern.quote(clave) + "=.*\\n", "");
            Path archivo = escribir(incompleto);
            assertThrows(IllegalArgumentException.class, () -> ConfiguracionCliente.cargar(archivo));
            String vacio = completo.replaceAll("(?m)^" + java.util.regex.Pattern.quote(clave) + "=.*", clave + "=");
            Path otro = escribir(vacio);
            assertThrows(IllegalArgumentException.class, () -> ConfiguracionCliente.cargar(otro));
        }
    }

    private Path escribir(String contenido) throws IOException {
        Path archivo = temporal.getRoot().toPath().resolve("cliente.properties");
        Files.write(archivo, contenido.getBytes(StandardCharsets.UTF_8));
        return archivo;
    }
}
