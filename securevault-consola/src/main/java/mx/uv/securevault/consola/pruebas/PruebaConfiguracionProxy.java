package mx.uv.securevault.consola.pruebas;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Comparator;
import java.util.stream.Stream;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.consola.SecurevaultConsola;
import mx.uv.securevault.consola.config.ConfiguracionProxy;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

/**
 * Prueba "hardcodeada" de proxy.properties. Imprime OK / FALLO.
 *
 * Requiere SECUREVAULT_ACCESS_KEY_ID y SECUREVAULT_PSK_BASE64 (como el Proxy).
 * Usa carpetas temporales y los puertos 15050 y 15051: no toca local/ ni el
 * proxy real.
 */
public final class PruebaConfiguracionProxy {

    private static int ok = 0;
    private static int fallos = 0;

    private PruebaConfiguracionProxy() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Prueba de proxy.properties ===\n");
        Path raiz = Files.createTempDirectory("sv-config");
        Path local = raiz.resolve("local");
        Path config = local.resolve("config");
        Files.createDirectories(config);
        try {
            probarArchivos(local, config);
            probarArranque(local, config);
        } finally {
            try (Stream<Path> archivos = Files.walk(raiz)) {
                archivos.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
    }

    private static void probarArchivos(Path local, Path config) throws IOException {
        ConfiguracionProxy d = ConfiguracionProxy.porDefecto();
        verificar("Sin archivo: valores locales de siempre (127.0.0.1:5050 → 127.0.0.1:5051)",
                d.getArchivo() == null && "127.0.0.1".equals(d.getEscuchaHost()) && d.getEscuchaPuerto() == 5050
                && "127.0.0.1".equals(d.getCoreHost()) && d.getCorePuerto() == 5051);

        Path completo = escribir(config, "completo.properties",
                "proxy.escucha.host=0.0.0.0", "proxy.escucha.puerto=6050",
                "core.host=127.0.0.1", "core.puerto=6051", "proxy.llaves.carpeta=../proxy");
        ConfiguracionProxy c = ConfiguracionProxy.cargar(completo);
        verificar("Lee direcciones y puertos del archivo",
                "0.0.0.0".equals(c.getEscuchaHost()) && c.getEscuchaPuerto() == 6050 && c.getCorePuerto() == 6051);
        verificar("La ruta relativa ../proxy se resuelve desde la carpeta del archivo (local/proxy)",
                c.getCarpetaLlaves().equals(local.resolve("proxy").toAbsolutePath().normalize()));
        verificar("0.0.0.0 se reconoce como 'acepta conexiones de otras computadoras'", c.aceptaConexionesExternas());

        ConfiguracionProxy parcial = ConfiguracionProxy.cargar(escribir(config, "parcial.properties", "core.puerto=7051"));
        verificar("Las propiedades que faltan toman el valor de siempre",
                parcial.getCorePuerto() == 7051 && parcial.getEscuchaPuerto() == 5050
                && "127.0.0.1".equals(parcial.getEscuchaHost()));

        error("Archivo inexistente → error claro", config.resolve("no-existe.properties"), "No existe");
        error("Puerto con letras → error que nombra la propiedad",
                escribir(config, "p1.properties", "proxy.escucha.puerto=abc"), "proxy.escucha.puerto");
        error("Puerto fuera de rango → error",
                escribir(config, "p2.properties", "core.puerto=70000"), "core.puerto");
        error("Propiedad mal escrita → error (evita errores de dedo silenciosos)",
                escribir(config, "p3.properties", "proxy.escucha.purto=5050"), "desconocida");
        error("Proxy y Core en el mismo puerto y dirección → error",
                escribir(config, "p4.properties", "proxy.escucha.puerto=5051"), "mismo puerto");
    }

    /** El proxy real arranca con la configuración: otros puertos y llaves de la carpeta indicada. */
    private static void probarArranque(Path local, Path config) throws Exception {
        AutenticacionProxy hmacProxy;
        AutenticacionProxy hmacCore;
        try {
            hmacProxy = AutenticacionProxy.desdeEntorno();
            hmacCore = AutenticacionProxy.desdeEntorno();
        } catch (IllegalArgumentException e) {
            System.out.println("  " + e.getMessage() + " (se omite la prueba de arranque)");
            fallos++;
            return;
        }
        char[] pass = "ContrasenaDePrueba-2026".toCharArray();
        LlavesProxy.generar(local.resolve("proxy"), pass.clone());
        ConfiguracionProxy c = ConfiguracionProxy.cargar(escribir(config, "proxy.properties",
                "proxy.escucha.host=127.0.0.1", "proxy.escucha.puerto=15050",
                "core.host=127.0.0.1", "core.puerto=15051", "proxy.llaves.carpeta=../proxy"));
        PrivateKey privada = LlavesProxy.cargarPrivada(c.getCarpetaLlaves(), pass.clone());
        PublicKey publica = LlavesProxy.cargarPublica(c.getCarpetaLlaves());
        verificar("Las llaves se cargan desde proxy.llaves.carpeta", privada != null && publica != null);

        ServerSocket core = ConexionLocal.escuchar(c.getCoreHost(), c.getCorePuerto());
        Thread t = new Thread(() -> {
            while (!core.isClosed()) {
                try (Socket s = core.accept()) {
                    MensajeRed m = JsonRed.leer(hmacCore.verificar(ConexionLocal.TRAMA_PROXY.leer(s.getInputStream())));
                    JsonObject d = new JsonObject();
                    d.addProperty("mensaje", "Servidor disponible");
                    ConexionLocal.TRAMA_JSON.escribir(s.getOutputStream(), JsonRed.escribir(RespuestaRed.exito(m, d)));
                } catch (IOException e) {
                    return;
                }
            }
        }, "core-simulado");
        t.setDaemon(true);
        t.start();
        Thread proxy = new Thread(() -> {
            try {
                SecurevaultConsola.escuchar(c, hmacProxy, privada);
            } catch (IOException e) {
                System.out.println("  No se pudo iniciar el proxy: " + e.getMessage());
            }
        }, "proxy");
        proxy.setDaemon(true);
        proxy.start();
        Thread.sleep(500);

        MensajeRed ping = MensajeRed.ping();
        CanalSeguro.Sobre sobre = CanalSeguro.cifrarPeticion(JsonRed.escribir(ping), publica);
        boolean llego;
        try (Socket s = ConexionLocal.conectar(c.getEscuchaHost(), c.getEscuchaPuerto(), 5000)) {
            CanalSeguro.TRAMA.escribir(s.getOutputStream(), sobre.getTrama());
            byte[] respuesta = CanalSeguro.descifrarRespuesta(CanalSeguro.TRAMA.leer(s.getInputStream()), sobre.getClave());
            llego = JsonRed.leerRespuesta(respuesta, ping).isOk()
                    && new String(respuesta, StandardCharsets.UTF_8).contains("Servidor disponible");
        } catch (IOException e) {
            System.out.println("  " + e);
            llego = false;
        }
        verificar("PING cifrado por los puertos del archivo (15050 → 15051) llega y regresa", llego);
        core.close();
    }

    private static Path escribir(Path carpeta, String nombre, String... lineas) throws IOException {
        Path archivo = carpeta.resolve(nombre);
        Files.write(archivo, String.join("\n", lineas).getBytes(StandardCharsets.UTF_8));
        return archivo;
    }

    private static void error(String descripcion, Path archivo, String debeDecir) {
        try {
            ConfiguracionProxy.cargar(archivo);
            verificar(descripcion + " (no hubo error)", false);
        } catch (IOException e) {
            verificar(descripcion + " → \"" + e.getMessage().replace(archivo.getParent().toString(), "…") + "\"",
                    e.getMessage().contains(debeDecir));
        }
    }

    private static void verificar(String descripcion, boolean condicion) {
        if (condicion) {
            ok++;
            System.out.println("  [OK]    " + descripcion);
        } else {
            fallos++;
            System.out.println("  [FALLO] " + descripcion);
        }
    }
}
