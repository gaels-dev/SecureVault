package mx.uv.securevault.cliente;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.seguridad.CifradorRSA;

final class ConfiguracionCliente {
    private static ConfiguracionCliente actual;
    private final String host;
    private final int puerto;
    private final Path publicaProxy;
    private final Path llavesUsuarios;

    private ConfiguracionCliente(Properties propiedades, Path base) {
        host = propiedades.getProperty("proxy.host", "127.0.0.1").trim();
        if (host.isEmpty() || host.contains("/") || host.contains("://")) {
            throw new IllegalArgumentException("proxy.host debe contener una IP o nombre de equipo.");
        }
        try {
            puerto = Integer.parseInt(propiedades.getProperty("proxy.puerto", "5050").trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("proxy.puerto debe ser un número entre 1 y 65535.");
        }
        if (puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException("proxy.puerto debe estar entre 1 y 65535.");
        }
        publicaProxy = resolver(base, propiedades, "proxy.llave.publica", "local/proxy/proxy-publica.pem");
        llavesUsuarios = resolver(base, propiedades, "usuario.llaves", "local/usuarios-generados/cliente.properties");
    }

    static ConfiguracionCliente cargar(Path archivo) throws IOException {
        Properties propiedades = new Properties();
        Path absoluta = archivo.toAbsolutePath().normalize();
        try (Reader entrada = Files.newBufferedReader(absoluta, StandardCharsets.UTF_8)) {
            propiedades.load(entrada);
        }
        for (String clave : new String[]{"proxy.host", "proxy.puerto", "proxy.llave.publica", "usuario.llaves"}) {
            if (propiedades.getProperty(clave) == null) {
                throw new IllegalArgumentException("Falta la propiedad " + clave + " en cliente.properties.");
            }
        }
        ConfiguracionCliente configuracion = new ConfiguracionCliente(propiedades, absoluta.getParent());
        return configuracion;
    }

    static synchronized void iniciar(Path archivo) throws IOException {
        if (archivo == null) {
            actual = predeterminada();
        } else {
            actual = cargar(archivo);
        }
    }

    static synchronized ConfiguracionCliente actual() throws IOException {
        if (actual == null) {
            actual = predeterminada();
        }
        return actual;
    }

    private static ConfiguracionCliente predeterminada() throws IOException {
        Path base = Paths.get("").toAbsolutePath();
        if (!Files.isDirectory(base.resolve("securevault-cliente"))
                && base.getFileName().toString().equals("securevault-cliente")) {
            base = base.getParent();
        }
        Path archivo = base.resolve("local/config/cliente.properties");
        if (Files.isRegularFile(archivo)) {
            return cargar(archivo);
        }
        ConfiguracionCliente configuracion = new ConfiguracionCliente(new Properties(), base);
        return configuracion;
    }

    private static Path resolver(Path base, Properties propiedades, String clave, String defecto) {
        String valor = propiedades.getProperty(clave, defecto).trim();
        if (valor.isEmpty()) {
            throw new IllegalArgumentException("Falta la ruta de " + clave + ".");
        }
        Path ruta = base.resolve(valor).toAbsolutePath().normalize();
        return ruta;
    }

    ClienteSeguro crearConexion() throws IOException {
        if (!Files.isRegularFile(publicaProxy)) {
            throw new IOException("No se encontró la llave pública configurada del Proxy.");
        }
        ClienteSeguro cliente = new ClienteSeguro(CifradorRSA.cargarPublicaPEM(publicaProxy), host, puerto);
        return cliente;
    }

    Path getLlavesUsuarios() {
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
