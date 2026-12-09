package mx.uv.securevault.common.pruebas;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import mx.uv.securevault.common.seguridad.CifradoHibrido;
import mx.uv.securevault.common.seguridad.CifradorAES;
import mx.uv.securevault.common.seguridad.CifradorRSA;
import mx.uv.securevault.common.seguridad.Codificacion;
import mx.uv.securevault.common.seguridad.CriptoException;
import mx.uv.securevault.common.seguridad.FirmaDigital;
import mx.uv.securevault.common.seguridad.HashSHA256;
import mx.uv.securevault.common.seguridad.Memoria;
import mx.uv.securevault.common.seguridad.ProtectorLlavePrivada;

public final class PruebasCripto {

    private static int ok = 0;
    private static int fallos = 0;

    private PruebasCripto() {
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Pruebas de la librería de seguridad SecureVault ===");
        System.out.println("Java " + System.getProperty("java.version")
                + " | AES máx. permitido: " + Cipher.getMaxAllowedKeyLength("AES") + " bits\n");

        probarAES();
        probarRSA();
        probarHibrido();
        probarLlaveProtegida();
        probarFirmaDigital();
        probarSHA256();
        probarMemoria();

        System.out.println("\n=== Resultado: " + ok + " OK, " + fallos + " FALLO(S) ===");
        if (fallos > 0) {
            System.exit(1);
        }
    }

    private static void probarAES() {
        System.out.println("[AES-256-GCM]");
        SecretKey k = CifradorAES.generarClave();
        String claro = "Orden 001 | $15,000.00 | Beneficiario: ACME SA de CV";
        String cifrado = CifradorAES.cifrarTexto(claro, k);
        System.out.println("  Claro:   " + claro);
        System.out.println("  Cifrado: " + cifrado);
        verificar("Cifrar y descifrar recupera el texto original",
                claro.equals(CifradorAES.descifrarTexto(cifrado, k)));
        verificar("Mismo texto cifrado dos veces da resultados distintos (IV aleatorio)",
                !cifrado.equals(CifradorAES.cifrarTexto(claro, k)));
        verificar("Clave de 256 bits", k.getEncoded().length == 32);
        byte[] alterado = Codificacion.desdeBase64(cifrado);
        alterado[20] ^= 0x01;
        verificarLanza("Un bit alterado es detectado (tag GCM)", () -> CifradorAES.descifrar(alterado, k));
        verificarLanza("Descifrar con otra clave falla",
                () -> CifradorAES.descifrarTexto(cifrado, CifradorAES.generarClave()));
    }

    private static void probarRSA() throws Exception {
        System.out.println("\n[RSA-2048 OAEP]");
        KeyPair par = CifradorRSA.generarParLlaves();
        byte[] secreto = Codificacion.utf8("clave-de-sesion-de-prueba");
        byte[] cifrado = CifradorRSA.cifrar(secreto, par.getPublic());
        verificar("Cifrar con pública y descifrar con privada",
                Arrays.equals(secreto, CifradorRSA.descifrar(cifrado, par.getPrivate())));
        KeyPair otro = CifradorRSA.generarParLlaves();
        verificarLanza("Descifrar con la privada equivocada falla",
                () -> CifradorRSA.descifrar(cifrado, otro.getPrivate()));
        verificar("Llave pública sobrevive a Base64",
                par.getPublic().equals(CifradorRSA.publicaDesdeBase64(CifradorRSA.publicaABase64(par.getPublic()))));
        Path pem = Files.createTempFile("sv-publica", ".pem");
        try {
            CifradorRSA.guardarPublicaPEM(par.getPublic(), pem);
            verificar("Llave pública se guarda y recarga en PEM", par.getPublic().equals(CifradorRSA.cargarPublicaPEM(pem)));
        } finally {
            Files.deleteIfExists(pem);
        }
    }

    private static void probarHibrido() {
        System.out.println("\n[Cifrado híbrido RSA + AES (handshake)]");
        KeyPair proxy = CifradorRSA.generarParLlaves();
        SecretKey sesionCliente = CifradorAES.generarClave();
        byte[] envuelta = CifradoHibrido.envolverClave(sesionCliente, proxy.getPublic());
        SecretKey sesionProxy = CifradoHibrido.desenvolverClave(envuelta, proxy.getPrivate());
        verificar("El proxy obtiene la misma clave de sesión que generó el cliente",
                Arrays.equals(sesionCliente.getEncoded(), sesionProxy.getEncoded()));
        String trama = CifradorAES.cifrarTexto("{\"accion\":\"PING\"}", sesionCliente);
        verificar("Trama cifrada por el cliente se descifra en el proxy",
                "{\"accion\":\"PING\"}".equals(CifradorAES.descifrarTexto(trama, sesionProxy)));
        byte[] grande = new byte[200_000];
        Arrays.fill(grande, (byte) 7);
        CifradoHibrido.Paquete p = CifradoHibrido.Paquete.desdeTexto(
                CifradoHibrido.cifrar(grande, proxy.getPublic()).aTexto());
        verificar("Mensaje de 200 KB cifrado/descifrado en un paquete híbrido",
                Arrays.equals(grande, CifradoHibrido.descifrar(p, proxy.getPrivate())));
    }

    private static void probarLlaveProtegida() throws Exception {
        System.out.println("\n[Llave privada protegida (ProtectorLlavePrivada + CifradorRSA)]");
        KeyPair par = CifradorRSA.generarParLlaves();
        char[] pass = "PassDelProxy#2026".toCharArray();
        String cifrada = ProtectorLlavePrivada.cifrar(par.getPrivate().getEncoded(), pass.clone(), "proxy");
        byte[] bytes = ProtectorLlavePrivada.descifrar(cifrada, pass.clone(), "proxy");
        PrivateKey recuperada = CifradorRSA.privadaDesdeBytes(bytes);
        Memoria.limpiar(bytes);
        verificar("La llave privada se cifra y se recupera igual",
                Arrays.equals(par.getPrivate().getEncoded(), recuperada.getEncoded()));
        try {
            ProtectorLlavePrivada.descifrar(cifrada, "otra".toCharArray(), "proxy");
            verificar("Contraseña incorrecta no abre la llave", false);
        } catch (java.security.GeneralSecurityException e) {
            verificar("Contraseña incorrecta no abre la llave", true);
        }
        Memoria.limpiar(pass);
    }

    private static void probarFirmaDigital() {
        System.out.println("\n[Firma digital SHA256withRSA]");
        KeyPair operador = CifradorRSA.generarParLlaves();
        byte[] orden = FirmaDigital.datosCanonicos("ORD-001", "15000.00", "ACME SA de CV", "Pago a proveedor");
        String firma = FirmaDigital.firmarBase64(orden, operador.getPrivate());
        verificar("Firma válida es aceptada", FirmaDigital.verificarBase64(orden, firma, operador.getPublic()));
        byte[] alterada = FirmaDigital.datosCanonicos("ORD-001", "95000.00", "ACME SA de CV", "Pago a proveedor");
        verificar("Orden con monto alterado es rechazada",
                !FirmaDigital.verificarBase64(alterada, firma, operador.getPublic()));
        verificar("Firma de otra persona es rechazada (no repudio)",
                !FirmaDigital.verificarBase64(orden, firma, CifradorRSA.generarParLlaves().getPublic()));
        verificar("Campos canónicos no son ambiguos (a|b,c ≠ a,b|c)",
                !Arrays.equals(FirmaDigital.datosCanonicos("a|b", "c"), FirmaDigital.datosCanonicos("a", "b|c")));
    }

    private static void probarSHA256() {
        System.out.println("\n[SHA-256 y bitácora encadenada]");
        verificar("SHA-256(\"abc\") coincide con el vector NIST",
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad".equals(HashSHA256.calcularHex("abc")));
        String[] registros = {"LOGIN operador1", "CREAR_ORDEN ORD-001", "APROBAR_ORDEN ORD-001"};
        String[] hashes = new String[registros.length];
        String anterior = HashSHA256.GENESIS;
        for (int i = 0; i < registros.length; i++) {
            hashes[i] = HashSHA256.encadenar(anterior, registros[i]);
            anterior = hashes[i];
        }
        verificar("Cadena íntegra se valida", validarCadena(registros, hashes) == -1);
        registros[1] = "CREAR_ORDEN ORD-999";
        verificar("Modificación detectada en el registro #2", validarCadena(registros, hashes) == 1);
    }

    private static int validarCadena(String[] registros, String[] hashes) {
        String anterior = HashSHA256.GENESIS;
        for (int i = 0; i < registros.length; i++) {
            if (!HashSHA256.iguales(HashSHA256.encadenar(anterior, registros[i]), hashes[i])) {
                return i;
            }
            anterior = hashes[i];
        }
        return -1;
    }

    private static void probarMemoria() {
        System.out.println("\n[Read-Once: limpieza de memoria]");
        char[] pin = {'1', '2', '3', '4'};
        byte[] bytes = Memoria.aBytesUtf8(pin);
        verificar("char[] → bytes UTF-8 sin String", Arrays.equals(bytes, Codificacion.utf8("1234")));
        Memoria.limpiar(pin);
        Memoria.limpiar(bytes);
        verificar("char[] y byte[] quedan en ceros", Arrays.equals(pin, new char[4]) && Arrays.equals(bytes, new byte[4]));
    }

    private interface Accion {
        void ejecutar() throws Exception;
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

    private static void verificarLanza(String descripcion, Accion accion) {
        try {
            accion.ejecutar();
            verificar(descripcion + " (no se lanzó excepción)", false);
        } catch (CriptoException e) {
            verificar(descripcion, true);
        } catch (Exception e) {
            verificar(descripcion + " (excepción inesperada: " + e + ")", false);
        }
    }
}
