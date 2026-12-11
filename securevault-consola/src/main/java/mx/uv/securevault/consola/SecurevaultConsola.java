package mx.uv.securevault.consola;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.CanalSeguro;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.ControlRepeticiones;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.consola.config.ConfiguracionProxy;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

public final class SecurevaultConsola {
    
    private static final int HILOS = 8;
    private static final int EN_ESPERA = 16;
    private static final int CONEXIONES_POR_IP_SEGUNDO = 10;
    private static final int SIMULTANEAS_POR_IP = 4;
    private static final int TIEMPO_MAX_CONEXION_S = 120;
    private static final int TIEMPO_ESPERA_CORE_MS = 10_000;
    private static final long AGRUPAR_EVENTOS_MS = 10_000;
    private final ConfiguracionProxy config;
    private final AutenticacionProxy autenticacion;
    private final PrivateKey llavePrivada;
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(CanalSeguro.VENTANA_MS);
    private final LimitadorConexiones limitador = new LimitadorConexiones(CONEXIONES_POR_IP_SEGUNDO, SIMULTANEAS_POR_IP);
    private final ThreadPoolExecutor hilos = new ThreadPoolExecutor(HILOS, HILOS, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(EN_ESPERA), fabricaHilos("proxy-cliente"));
    private final ScheduledExecutorService vigilante = Executors.newSingleThreadScheduledExecutor(fabricaHilos("proxy-vigilante"));
    private final ReportadorEventos eventos = new ReportadorEventos(AGRUPAR_EVENTOS_MS, this::enviarEventoACore);

    private SecurevaultConsola(ConfiguracionProxy config, AutenticacionProxy autenticacion, PrivateKey llavePrivada) {
        this.config = config;
        this.autenticacion = autenticacion;
        this.llavePrivada = llavePrivada;
    }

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

    public static void escuchar(AutenticacionProxy autenticacion, PrivateKey llavePrivada) throws IOException {
        escuchar(ConfiguracionProxy.porDefecto(), autenticacion, llavePrivada);
    }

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
            System.out.println("Atiende hasta " + HILOS + " clientes a la vez; por IP: "
                    + CONEXIONES_POR_IP_SEGUNDO + " conexiones/s y " + SIMULTANEAS_POR_IP + " abiertas");
            while (true) {
                Socket cliente = servidor.accept();
                String ip = cliente.getInetAddress().getHostAddress();
                if (!limitador.admitir(ip)) {
                    System.err.println("Proxy rechazó una conexión de " + ip + ": demasiadas conexiones");
                    eventos.reportar(ReportadorEventos.EXCESO_PETICIONES, ip, "Más de " + CONEXIONES_POR_IP_SEGUNDO
                            + " conexiones por segundo o más de " + SIMULTANEAS_POR_IP + " abiertas a la vez");
                    cerrar(cliente);
                    continue;
                }
                try {
                    hilos.execute(() -> atenderConexion(cliente, ip));
                } catch (RejectedExecutionException ex) {
                    limitador.liberar(ip);
                    System.err.println("Proxy rechazó una conexión de " + ip + ": proxy ocupado");
                    eventos.reportar(ReportadorEventos.EXCESO_PETICIONES, ip, "Proxy ocupado: todos los hilos y la fila llenos");
                    cerrar(cliente);
                }
            }
        }
    }

    private void atenderConexion(Socket cliente, String ip) {
        ScheduledFuture<?> limite = vigilante.schedule(() -> cerrar(cliente), TIEMPO_MAX_CONEXION_S, TimeUnit.SECONDS);
        try (Socket c = cliente) {
            atender(c, ip);
        } catch (RechazoSeguridad ex) {
            System.err.println("Proxy rechazó una conexión de " + ip + " (" + ex.getTipo() + "): " + ex.getMessage());
            eventos.reportar(ex.getTipo(), ip, ex.getMessage());
        } catch (RuntimeException ex) {
            System.err.println("Proxy rechazó una conexión de " + ip + ": petición mal formada");
            eventos.reportar(ReportadorEventos.TRAMA_INVALIDA, ip, "Petición mal formada");
        } catch (IOException ex) {
            String motivo = ex.getMessage() != null ? ex.getMessage() : "el cliente cerró la conexión";
            System.err.println("Proxy rechazó una conexión de " + ip + ": " + motivo);
        } finally {
            limite.cancel(false);
            limitador.liberar(ip);
        }
    }

    private static void cerrar(Socket socket) {
        try {
            socket.close();
        } catch (IOException ex) {
            
        }
    }

    private static ThreadFactory fabricaHilos(String nombre) {
        AtomicInteger contador = new AtomicInteger();
        return tarea -> {
            Thread hilo = new Thread(tarea, nombre + "-" + contador.incrementAndGet());
            hilo.setDaemon(true);
            return hilo;
        };
    }

    private void atender(Socket cliente, String ip) throws IOException {
        cliente.setSoTimeout(1500);
        byte[] trama = leerTrama(cliente);
        CanalSeguro.PeticionAbierta abierta;
        try {
            abierta = CanalSeguro.abrirPeticion(trama, llavePrivada, repeticiones);
        } catch (IOException ex) {
            throw new RechazoSeguridad(ReportadorEventos.CANAL_INVALIDO, ex.getMessage());
        }
        byte[] contenido = abierta.getMensaje();
        if (contenido.length > ConexionLocal.MAX_JSON_BYTES) {
            throw new RechazoSeguridad(ReportadorEventos.PING_DE_LA_MUERTE,
                    "Mensaje de " + contenido.length + " bytes (máximo " + ConexionLocal.MAX_JSON_BYTES + ")");
        }
        MensajeRed peticion;
        try {
            peticion = JsonRed.leer(contenido);
        } catch (IOException ex) {
            throw new RechazoSeguridad(ReportadorEventos.TRAMA_INVALIDA, ex.getMessage());
        }
        byte[] respuesta;
        if (peticion.getAccion() == TipoAccion.EVENTO_SEGURIDAD) {
            System.err.println("Proxy bloqueó un EVENTO_SEGURIDAD enviado por el cliente " + ip);
            eventos.reportar(ReportadorEventos.CANAL_INVALIDO, ip, "Un cliente intentó enviar EVENTO_SEGURIDAD");
            respuesta = JsonRed.escribir(RespuestaRed.error(peticion, "ACCION_NO_PERMITIDA", "Operación no permitida"));
        } else {
            try {
                respuesta = reenviar(contenido, peticion);
            } catch (IOException ex) {
                System.err.println("Proxy no recibió una respuesta válida de Core");
                respuesta = JsonRed.escribir(RespuestaRed.error(peticion, "CORE_NO_DISPONIBLE",
                        "El servidor no pudo responder"));
            }
        }
        CanalSeguro.TRAMA.escribir(cliente.getOutputStream(), CanalSeguro.cifrarRespuesta(respuesta, abierta.getClave()));
    }

    private static byte[] leerTrama(Socket cliente) throws IOException {
        DataInputStream entrada = new DataInputStream(cliente.getInputStream());
        int longitud = entrada.readInt();
        if (longitud < 1 || longitud > CanalSeguro.MAX_TRAMA_BYTES) {
            throw new RechazoSeguridad(ReportadorEventos.PING_DE_LA_MUERTE,
                    "Trama anunciada de " + longitud + " bytes (máximo " + CanalSeguro.MAX_TRAMA_BYTES + ")");
        }
        byte[] trama = new byte[longitud];
        entrada.readFully(trama);
        return trama;
    }

    private void enviarEventoACore(MensajeRed evento) throws IOException {
        try (Socket servidor = ConexionLocal.conectar(config.getCoreHost(), config.getCorePuerto(), TIEMPO_ESPERA_CORE_MS)) {
            ConexionLocal.TRAMA_PROXY.escribir(servidor.getOutputStream(), autenticacion.firmar(JsonRed.escribir(evento)));
            RespuestaRed respuesta = JsonRed.leerRespuesta(ConexionLocal.TRAMA_JSON.leer(servidor.getInputStream()), evento);
            if (!respuesta.isOk()) {
                System.err.println("Core no registró el evento: " + respuesta.getError().getCodigo());
            }
        }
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
