package mx.uv.securevault.cliente;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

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

    private Path escribir(String contenido) throws IOException {
        Path archivo = temporal.getRoot().toPath().resolve("cliente.properties");
        Files.write(archivo, contenido.getBytes(StandardCharsets.UTF_8));
        return archivo;
    }
}
