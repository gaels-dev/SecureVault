package mx.uv.securevault.consola.config;

import java.io.IOException;
import java.io.Reader;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

/**
 * Configuración de arranque del Proxy (local/config/proxy.properties).
 *
 * Sin archivo se usan los valores locales de siempre. Con archivo, las claves
 * que falten toman esos mismos valores. Las rutas relativas se resuelven desde
 * la carpeta que contiene el archivo. Los secretos NO van aquí: siguen en
 * variables de entorno.
 */
public final class ConfiguracionProxy {

    public static final String HOST_LOCAL = "127.0.0.1";
    public static final String ESCUCHA_HOST = "proxy.escucha.host";
    public static final String ESCUCHA_PUERTO = "proxy.escucha.puerto";
    public static final String CORE_HOST = "core.host";
    public static final String CORE_PUERTO = "core.puerto";
    public static final String CARPETA_LLAVES = "proxy.llaves.carpeta";
    private static final Set<String> CLAVES = new HashSet<>(Arrays.asList(
            ESCUCHA_HOST, ESCUCHA_PUERTO, CORE_HOST, CORE_PUERTO, CARPETA_LLAVES));

    private final String escuchaHost;
    private final int escuchaPuerto;
    private final String coreHost;
    private final int corePuerto;
    private final Path carpetaLlaves;
    private final Path archivo;

    private ConfiguracionProxy(String escuchaHost, int escuchaPuerto, String coreHost, int corePuerto,
            Path carpetaLlaves, Path archivo) {
        this.escuchaHost = escuchaHost;
        this.escuchaPuerto = escuchaPuerto;
        this.coreHost = coreHost;
        this.corePuerto = corePuerto;
        this.carpetaLlaves = carpetaLlaves;
        this.archivo = archivo;
    }

    /** Los valores de siempre: todo en esta computadora, puertos 5050 y 5051, llaves en local/proxy. */
    public static ConfiguracionProxy porDefecto() {
        return new ConfiguracionProxy(HOST_LOCAL, ConexionLocal.PUERTO_PROXY, HOST_LOCAL,
                ConexionLocal.PUERTO_CORE, LlavesProxy.carpetaPorDefecto(), null);
    }

    public static ConfiguracionProxy cargar(Path archivo) throws IOException {
        Path ruta = archivo.toAbsolutePath().normalize();
        if (!Files.isRegularFile(ruta)) {
            throw new IOException("No existe el archivo de configuración del proxy: " + ruta);
        }
        Properties p = new Properties();
        try (Reader lector = Files.newBufferedReader(ruta, StandardCharsets.UTF_8)) {
            p.load(lector);
        } catch (IllegalArgumentException ex) {
            throw new IOException("El archivo de configuración del proxy está mal formado: " + ruta);
        }
        for (String clave : p.stringPropertyNames()) {
            if (!CLAVES.contains(clave)) {
                throw new IOException("Propiedad desconocida en " + ruta.getFileName() + ": " + clave
                        + " (válidas: " + ESCUCHA_HOST + ", " + ESCUCHA_PUERTO + ", " + CORE_HOST + ", "
                        + CORE_PUERTO + ", " + CARPETA_LLAVES + ")");
            }
        }

        String escuchaHost = host(p, ESCUCHA_HOST);
        int escuchaPuerto = puerto(p, ESCUCHA_PUERTO, ConexionLocal.PUERTO_PROXY);
        String coreHost = host(p, CORE_HOST);
        int corePuerto = puerto(p, CORE_PUERTO, ConexionLocal.PUERTO_CORE);
        String carpeta = texto(p, CARPETA_LLAVES);
        Path carpetaLlaves = carpeta == null
                ? LlavesProxy.carpetaPorDefecto()
                : ruta.getParent().resolve(carpeta).normalize();

        if (escuchaPuerto == corePuerto && mismaDireccion(escuchaHost, coreHost)) {
            throw new IOException("El proxy y Core no pueden usar el mismo puerto (" + corePuerto
                    + ") en la misma dirección");
        }
        return new ConfiguracionProxy(escuchaHost, escuchaPuerto, coreHost, corePuerto, carpetaLlaves, ruta);
    }

    private static String texto(Properties p, String clave) {
        String valor = p.getProperty(clave);
        return valor == null || valor.trim().isEmpty() ? null : valor.trim();
    }

    private static String host(Properties p, String clave) throws IOException {
        String valor = texto(p, clave);
        if (valor == null) {
            return HOST_LOCAL;
        }
        try {
            InetAddress.getByName(valor);
            return valor;
        } catch (UnknownHostException ex) {
            throw new IOException("Dirección inválida en " + clave + ": " + valor);
        }
    }

    private static int puerto(Properties p, String clave, int porDefecto) throws IOException {
        String valor = texto(p, clave);
        if (valor == null) {
            return porDefecto;
        }
        try {
            int numero = Integer.parseInt(valor);
            if (numero >= 1 && numero <= 65535) {
                return numero;
            }
        } catch (NumberFormatException ex) {
            // se informa abajo
        }
        throw new IOException("Puerto inválido en " + clave + ": " + valor + " (debe ser de 1 a 65535)");
    }

    private static boolean mismaDireccion(String a, String b) throws IOException {
        InetAddress da = InetAddress.getByName(a);
        InetAddress db = InetAddress.getByName(b);
        return da.equals(db) || da.isAnyLocalAddress() || db.isAnyLocalAddress();
    }

    public String getEscuchaHost() {
        return escuchaHost;
    }

    public int getEscuchaPuerto() {
        return escuchaPuerto;
    }

    public String getCoreHost() {
        return coreHost;
    }

    public int getCorePuerto() {
        return corePuerto;
    }

    public Path getCarpetaLlaves() {
        return carpetaLlaves;
    }

    /** Ruta del archivo leído, o null si se usan los valores por defecto. */
    public Path getArchivo() {
        return archivo;
    }

    public boolean aceptaConexionesExternas() throws IOException {
        return !InetAddress.getByName(escuchaHost).isLoopbackAddress();
    }
}
