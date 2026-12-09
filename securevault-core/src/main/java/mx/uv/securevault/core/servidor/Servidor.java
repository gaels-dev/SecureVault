package mx.uv.securevault.core.servidor;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
/**
 *
 * @author lesli
 */
public class Servidor {
    private final AutenticacionProxy autenticacion;
    private final Despachador despachador = new Despachador();
    private final ExecutorService hilos;

    public Servidor(AutenticacionProxy autenticacion, int numeroHilos) {
        this.autenticacion = autenticacion;
        this.hilos = Executors.newFixedThreadPool(numeroHilos);
    }

    public void iniciar() throws IOException {
        try (ServerSocket servidor = ConexionLocal.escuchar(ConexionLocal.PUERTO_CORE)) {
            System.out.println("Core escuchando en el puerto " + ConexionLocal.PUERTO_CORE);
            
            while (true) {
                Socket proxy = servidor.accept();
                hilos.execute(new ManejadorCliente(proxy, autenticacion, despachador));
            }
        }
    }
}
