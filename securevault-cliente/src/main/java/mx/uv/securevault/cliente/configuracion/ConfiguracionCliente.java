package mx.uv.securevault.cliente.configuracion;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.seguridad.CifradorRSA;

/**
 *
 * @author gaels
 */
public final class ConfiguracionCliente {
    private static ConfiguracionCliente actual;
    private final String host;
    private final int puerto;
    private final Path publicaProxy;
    private final Path llavesUsuarios;

    private ConfiguracionCliente(Properties propiedades, Path base) {
        host = texto(propiedades, "proxy.host");
        if (host.isEmpty() || host.contains("/") || host.contains("://")) {
            throw new IllegalArgumentException("proxy.host debe contener una IP o nombre de equipo.");
        }
        try {
            puerto = Integer.parseInt(texto(propiedades, "proxy.puerto"));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("proxy.puerto debe ser un número entre 1 y 65535.");
        }
        if (puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException("proxy.puerto debe estar entre 1 y 65535.");
        }
        publicaProxy = resolver(base, propiedades, "proxy.llave.publica");
        llavesUsuarios = resolver(base, propiedades, "usuario.llaves");
    }

    static ConfiguracionCliente cargar(Path archivo) throws IOException {
        Properties propiedades = new Properties();
        Path absoluta = archivo.toAbsolutePath().normalize();
        try (Reader entrada = Files.newBufferedReader(absoluta, StandardCharsets.UTF_8)) {
            propiedades.load(entrada);
        }
        ConfiguracionCliente configuracion = new ConfiguracionCliente(propiedades, absoluta.getParent());
        return configuracion;
    }

    public static synchronized void iniciar(Path archivo) throws IOException {
        if (archivo == null) {
            actual = predeterminada();
        } else {
            actual = cargar(archivo);
        }
    }

    public static synchronized ConfiguracionCliente actual() throws IOException {
        if (actual == null) {
            actual = predeterminada();
        }
        return actual;
    }

    private static ConfiguracionCliente predeterminada() throws IOException {
        ConfiguracionCliente configuracion = cargarDesdeDirectorio(Paths.get(""));
        return configuracion;
    }

    static ConfiguracionCliente cargarDesdeDirectorio(Path directorio) throws IOException {
        Path base = directorio.toAbsolutePath().normalize();
        if (!Files.isDirectory(base.resolve("securevault-cliente"))
                && base.getFileName() != null
                && base.getFileName().toString().equals("securevault-cliente")) {
            base = base.getParent();
        }
        Path archivo = base.resolve("local/config/cliente.properties");
        if (!Files.isRegularFile(archivo)) {
            throw new IOException("No se encontró local/config/cliente.properties. "
                    + "Crea el archivo o indica su ruta como argumento.");
        }
        ConfiguracionCliente configuracion = cargar(archivo);
        return configuracion;
    }

    private static String texto(Properties propiedades, String clave) {
        String valor = propiedades.getProperty(clave);
        if (valor == null || valor.trim().isEmpty()) {
            throw new IllegalArgumentException("Falta la propiedad " + clave + " en cliente.properties.");
        }
        String contenido = valor.trim();
        return contenido;
    }

    private static Path resolver(Path base, Properties propiedades, String clave) {
        String valor = texto(propiedades, clave);
        Path ruta = base.resolve(valor).toAbsolutePath().normalize();
        return ruta;
    }

    public ClienteSeguro crearConexion() throws IOException {
        if (!Files.isRegularFile(publicaProxy)) {
            throw new IOException("No se encontró la llave pública configurada del Proxy.");
        }
        ClienteSeguro cliente = new ClienteSeguro(CifradorRSA.cargarPublicaPEM(publicaProxy), host, puerto);
        return cliente;
    }

    public Path getLlavesUsuarios() {
        return llavesUsuarios;
    }

    Path getPublicaProxy() {
        return publicaProxy;
    }

    String getHost() {
        return host;
    }

    int getPuerto() {
        return puerto;
    }
}
