package mx.uv.securevault.consola;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.util.concurrent.TimeUnit;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.consola.config.ConfiguracionProxy;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

public final class SecurevaultConsola {
    private static final int MAX_CONEXIONES_POR_SEGUNDO = 10;
    private static final int TIEMPO_ESPERA_CORE_MS = 10_000;
    private static final int MAX_MENSAJE_BYTES = 4096;
    private final ConfiguracionProxy config;
    private final AutenticacionProxy autenticacion;
    private final PrivateKey llavePrivada;
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(CanalSeguro.VENTANA_MS);
    private long inicioVentana = System.nanoTime();
    private int conexionesEnVentana;

    private SecurevaultConsola(ConfiguracionProxy config, AutenticacionProxy autenticacion, PrivateKey llavePrivada) {
        this.config = config;
        this.autenticacion = autenticacion;
        this.llavePrivada = llavePrivada;
    }

    /** Uso: SecurevaultConsola [ruta/proxy.properties]. Sin argumento usa los valores locales de siempre. */
    public static void main(String[] args) {
        ConfiguracionProxy config;
        try {
            if (args.length > 1) {
                throw new IOException("Uso: SecurevaultConsola [ruta/proxy.properties]");
            }
            config = args.length == 1 ? ConfiguracionProxy.cargar(Paths.get(args[0])) : ConfiguracionProxy.porDefecto();
        } catch (IOException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
            return;
        }
        System.out.println(config.getArchivo() == null
                ? "Configuración: valores locales por defecto (sin archivo)"
                : "Configuración: " + config.getArchivo());

        try {
            AutenticacionProxy autenticacion = AutenticacionProxy.desdeEntorno();
            PrivateKey llavePrivada = cargarLlavePrivada(config.getCarpetaLlaves());
            new SecurevaultConsola(config, autenticacion, llavePrivada).escuchar();
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (NoSuchFileException ex) {
            System.err.println("No existen las llaves del proxy en " + config.getCarpetaLlaves().toAbsolutePath()
                    + ". Ejecuta GeneradorLlavesProxy una vez o revisa " + ConfiguracionProxy.CARPETA_LLAVES + ".");
            System.exit(1);
        } catch (GeneralSecurityException ex) {
            System.err.println("No se pudo abrir la llave del proxy: contraseña incorrecta o archivo alterado");
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo abrir o mantener el puerto del proxy ("
                    + config.getEscuchaHost() + ":" + config.getEscuchaPuerto() + "): " + ex.getMessage());
            System.exit(1);
        }
    }

    /** Arranca el proxy con los valores por defecto y llaves ya cargadas (lo usan las pruebas). */
    public static void escuchar(AutenticacionProxy autenticacion, PrivateKey llavePrivada) throws IOException {
        escuchar(ConfiguracionProxy.porDefecto(), autenticacion, llavePrivada);
    }

    /** Arranca el proxy con una configuración y llaves ya cargadas (lo usan las pruebas). */
    public static void escuchar(ConfiguracionProxy config, AutenticacionProxy autenticacion, PrivateKey llavePrivada)
            throws IOException {
        new SecurevaultConsola(config, autenticacion, llavePrivada).escuchar();
    }

    private static PrivateKey cargarLlavePrivada(Path carpeta) throws IOException, GeneralSecurityException {
        char[] contrasena = LlavesProxy.contrasenaDesdeEntorno();
        try {
            PrivateKey privada = LlavesProxy.cargarPrivada(carpeta, contrasena);
            System.out.println("Llave del proxy cargada de " + carpeta.toAbsolutePath().normalize()
                    + ". Huella: " + LlavesProxy.huella(LlavesProxy.cargarPublica(carpeta)));
            return privada;
        } finally {
            Memoria.limpiar(contrasena);
        }
    }

    private void escuchar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(config.getEscuchaHost(), config.getEscuchaPuerto())) {
            System.out.println("Proxy escuchando en " + config.getEscuchaHost() + ":" + config.getEscuchaPuerto()
                    + " → Core en " + config.getCoreHost() + ":" + config.getCorePuerto());
            if (config.aceptaConexionesExternas()) {
                System.out.println("Aviso: el proxy acepta conexiones de otras computadoras");
            }
            while (true) {
                Socket aceptado = servidor.accept();
                try (Socket cliente = aceptado) {
                    if (admitirConexionLocal()) {
                        atender(cliente);
                    }
                } catch (IOException ex) {
                    System.err.println("Proxy rechazó una conexión: " + ex.getMessage());
                }
            }
        }
    }

    private boolean admitirConexionLocal() {
        long ahora = System.nanoTime();
        if (ahora - inicioVentana >= TimeUnit.SECONDS.toNanos(1)) {
            inicioVentana = ahora;
            conexionesEnVentana = 0;
        }
        return ++conexionesEnVentana <= MAX_CONEXIONES_POR_SEGUNDO;
    }

    private void atender(Socket cliente) throws IOException {
        cliente.setSoTimeout(1500);
        byte[] trama = CanalSeguro.TRAMA.leer(cliente.getInputStream());
        CanalSeguro.PeticionAbierta abierta = CanalSeguro.abrirPeticion(trama, llavePrivada, repeticiones);
        byte[] contenido = abierta.getMensaje();
        if (contenido.length > MAX_MENSAJE_BYTES) {
            throw new IOException("Mensaje demasiado grande");
        }
        MensajeRed peticion = JsonRed.leer(contenido);
        byte[] respuesta;
        try {
            respuesta = reenviar(contenido, peticion);
        } catch (IOException ex) {
            System.err.println("Proxy no recibió una respuesta válida de Core");
            respuesta = JsonRed.escribir(RespuestaRed.error(peticion, "CORE_NO_DISPONIBLE",
                    "El servidor no pudo responder"));
        }
        CanalSeguro.TRAMA.escribir(cliente.getOutputStream(), CanalSeguro.cifrarRespuesta(respuesta, abierta.getClave()));
    }

    private byte[] reenviar(byte[] contenido, MensajeRed peticion) throws IOException {
        try (Socket servidor = ConexionLocal.conectar(config.getCoreHost(), config.getCorePuerto(), TIEMPO_ESPERA_CORE_MS)) {
            ConexionLocal.TRAMA_PROXY.escribir(servidor.getOutputStream(), autenticacion.firmar(contenido));
            byte[] respuesta = ConexionLocal.TRAMA_JSON.leer(servidor.getInputStream());
            JsonRed.leerRespuesta(respuesta, peticion);
            return respuesta;
        }
    }
}
