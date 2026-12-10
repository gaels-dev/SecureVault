package mx.uv.securevault.consola.herramientas;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

public final class GeneradorLlavesProxy {

    private GeneradorLlavesProxy() {
    }

    public static void main(String[] args) {
        char[] contrasena = null;
        try {
            if (args.length > 1) {
                throw new IllegalArgumentException("Uso: GeneradorLlavesProxy [carpeta-de-salida]");
            }
            Path carpeta = args.length == 1 ? Paths.get(args[0]) : LlavesProxy.carpetaPorDefecto();
            contrasena = LlavesProxy.contrasenaDesdeEntorno();
            String huella = LlavesProxy.generar(carpeta, contrasena);

            System.out.println("Llaves del proxy generadas en " + carpeta.toAbsolutePath().normalize());
            System.out.println("  " + LlavesProxy.ARCHIVO_PRIVADA + "  (privada, cifrada; NO compartir)");
            System.out.println("  " + LlavesProxy.ARCHIVO_PUBLICA + "  (pública; es la que usa el cliente)");
            System.out.println("Huella de la llave pública: " + huella);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        } catch (IOException | GeneralSecurityException ex) {
            System.err.println("No se pudieron generar las llaves del proxy: " + ex.getMessage());
            System.exit(1);
        } finally {
            Memoria.limpiar(contrasena);
        }
    }
}
