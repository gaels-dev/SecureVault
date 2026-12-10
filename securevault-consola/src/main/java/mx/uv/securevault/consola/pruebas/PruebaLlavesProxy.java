package mx.uv.securevault.consola.pruebas;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Arrays;
import mx.uv.securevault.common.seguridad.CifradoHibrido;
import mx.uv.securevault.common.seguridad.Codificacion;
import mx.uv.securevault.consola.seguridad.LlavesProxy;

public final class PruebaLlavesProxy {

    private static int ok = 0;
    private static int fallos = 0;

    private PruebaLlavesProxy() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Pruebas de las llaves del Proxy ===\n");
        Path carpeta = Files.createTempDirectory("sv-proxy").resolve("llaves");
        char[] contrasena = "PassDelProxy#2026".toCharArray();

        try {
            String huella = LlavesProxy.generar(carpeta, contrasena.clone());
            System.out.println("  Huella: " + huella);
            Path privada = carpeta.resolve(LlavesProxy.ARCHIVO_PRIVADA);
            Path publica = carpeta.resolve(LlavesProxy.ARCHIVO_PUBLICA);
            verificar("Se crean los dos archivos", Files.isRegularFile(privada) && Files.isRegularFile(publica));

            String contenido = new String(Files.readAllBytes(privada), StandardCharsets.US_ASCII);
            verificar("El archivo de la privada no está en claro (no es un PEM)", !contenido.contains("PRIVATE KEY"));

            PublicKey pub = LlavesProxy.cargarPublica(carpeta);
            PrivateKey priv = LlavesProxy.cargarPrivada(carpeta, contrasena.clone());
            verificar("La huella impresa corresponde a la pública guardada", huella.equals(LlavesProxy.huella(pub)));

            byte[] mensaje = Codificacion.utf8("{\"accion\":\"PING\"}");
            CifradoHibrido.Paquete paquete = CifradoHibrido.cifrar(mensaje, pub);
            verificar("Lo cifrado con la pública del archivo lo abre la privada del archivo",
                    Arrays.equals(mensaje, CifradoHibrido.descifrar(paquete, priv)));

            try {
                LlavesProxy.cargarPrivada(carpeta, "OtraContrasena99".toCharArray());
                verificar("Contraseña incorrecta no abre la llave", false);
            } catch (GeneralSecurityException e) {
                verificar("Contraseña incorrecta no abre la llave", true);
            }

            try {
                LlavesProxy.generar(carpeta, contrasena.clone());
                verificar("No sobreescribe llaves existentes", false);
            } catch (IllegalStateException e) {
                verificar("No sobreescribe llaves existentes", true);
            }

            try {
                LlavesProxy.validarContrasena("corta".toCharArray());
                verificar("Rechaza contraseñas de menos de " + LlavesProxy.MIN_CONTRASENA + " caracteres", false);
            } catch (IllegalArgumentException e) {
                verificar("Rechaza contraseñas de menos de " + LlavesProxy.MIN_CONTRASENA + " caracteres", true);
            }
        } finally {
            for (String f : new String[]{LlavesProxy.ARCHIVO_PRIVADA, LlavesProxy.ARCHIVO_PUBLICA}) {
                Files.deleteIfExists(carpeta.resolve(f));
            }
            Files.deleteIfExists(carpeta);
            Files.deleteIfExists(carpeta.getParent());
        }

        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        System.exit(fallos > 0 ? 1 : 0);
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
