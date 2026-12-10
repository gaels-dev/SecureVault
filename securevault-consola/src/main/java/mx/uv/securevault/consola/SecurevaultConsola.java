package mx.uv.securevault.consola;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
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
import mx.uv.securevault.consola.seguridad.LlavesProxy;

public final class SecurevaultConsola {
    private static final int MAX_CONEXIONES_POR_SEGUNDO = 10;
    private static final int TIEMPO_ESPERA_CORE_MS = 10_000;
    private static final int MAX_MENSAJE_BYTES = 4096;
    private final AutenticacionProxy autenticacion;
    private final PrivateKey llavePrivada;
    private final ControlRepeticiones repeticiones = new ControlRepeticiones(CanalSeguro.VENTANA_MS);
    private long inicioVentana = System.nanoTime();
    private int conexionesEnVentana;

    private SecurevaultConsola(AutenticacionProxy autenticacion, PrivateKey llavePrivada) {
        this.autenticacion = autenticacion;
        this.llavePrivada = llavePrivada;
    }

    public static void main(String[] args) {
        try {
            AutenticacionProxy autenticacion = AutenticacionProxy.desdeEntorno();
            PrivateKey llavePrivada = cargarLlavePrivada();
            new SecurevaultConsola(autenticacion, llavePrivada).escuchar();
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (NoSuchFileException ex) {
            System.err.println("No existen las llaves del proxy. Ejecuta GeneradorLlavesProxy una vez.");
            System.exit(1);
        } catch (GeneralSecurityException ex) {
            System.err.println("No se pudo abrir la llave del proxy: contraseña incorrecta o archivo alterado");
            System.exit(1);
        } catch (IOException ex) {
            System.err.println("No se pudo abrir o mantener el puerto local del proxy (5050)");
            System.exit(1);
        }
    }

    public static void escuchar(AutenticacionProxy autenticacion, PrivateKey llavePrivada) throws IOException {
        new SecurevaultConsola(autenticacion, llavePrivada).escuchar();
    }

    private static PrivateKey cargarLlavePrivada() throws IOException, GeneralSecurityException {
        Path carpeta = LlavesProxy.carpetaPorDefecto();
        char[] contrasena = LlavesProxy.contrasenaDesdeEntorno();
        try {
            PrivateKey privada = LlavesProxy.cargarPrivada(carpeta, contrasena);
            System.out.println("Llave del proxy cargada. Huella: "
                    + LlavesProxy.huella(LlavesProxy.cargarPublica(carpeta)));
            return privada;
        } finally {
            Memoria.limpiar(contrasena);
        }
    }

    private void escuchar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(ConexionLocal.PUERTO_PROXY)) {
            System.out.println("Proxy escuchando en el puerto local " + ConexionLocal.PUERTO_PROXY);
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
        try (Socket servidor = ConexionLocal.conectar(ConexionLocal.PUERTO_CORE, TIEMPO_ESPERA_CORE_MS)) {
            ConexionLocal.TRAMA_PROXY.escribir(servidor.getOutputStream(), autenticacion.firmar(contenido));
            byte[] respuesta = ConexionLocal.TRAMA_JSON.leer(servidor.getInputStream());
            JsonRed.leerRespuesta(respuesta, peticion);
            return respuesta;
        }
    }
}
