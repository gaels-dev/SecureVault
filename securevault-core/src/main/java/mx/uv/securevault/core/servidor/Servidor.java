package mx.uv.securevault.core.servidor;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.core.bitacora.Bitacora;
/**
 *
 * @author lesli
 */
public class Servidor {
    private final AutenticacionProxy autenticacion;
    private final Despachador despachador;
    private final ExecutorService hilos;
    private final Bitacora bitacora;

    public Servidor(AutenticacionProxy autenticacion, Bitacora bitacora,
            Despachador despachador, int numeroHilos) {
        this.autenticacion = autenticacion;
        this.hilos = Executors.newFixedThreadPool(numeroHilos);
        this.bitacora = bitacora;
        this.despachador = despachador;
    }

    public void iniciar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(ConexionLocal.PUERTO_CORE)) {
            System.out.println("Core escuchando en el puerto " + ConexionLocal.PUERTO_CORE);
            
            while (true) {
                Socket proxy = servidor.accept();
                hilos.execute(new ManejadorCliente(proxy, autenticacion, 
                        despachador, bitacora));
            }
        }
    }
}
