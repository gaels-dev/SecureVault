package mx.uv.securevault.cliente;

import java.math.BigDecimal;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class OrdenDemo {
    enum Estado { PENDIENTE, APROBADA, RECHAZADA }

    private final BigDecimal monto;
    private final String beneficiario;
    private final String descripcion;
    private final String respaldo;
    private final String hashRespaldo;
    private Estado estado = Estado.PENDIENTE;

    OrdenDemo(BigDecimal monto, String beneficiario, String descripcion, File respaldo) throws IOException {
        this.monto = monto;
        this.beneficiario = beneficiario;
        this.descripcion = descripcion;
        this.respaldo = respaldo.getName();
        this.hashRespaldo = calcularHash(respaldo);
    }

    private static String calcularHash(File archivo) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream entrada = Files.newInputStream(archivo.toPath())) {
                byte[] bloque = new byte[8192];
                int leidos;
                while ((leidos = entrada.read(bloque)) != -1) {
                    digest.update(bloque, 0, leidos);
                }
            }
            StringBuilder hexadecimal = new StringBuilder();
            for (byte valor : digest.digest()) {
                hexadecimal.append(Character.forDigit((valor & 255) >>> 4, 16));
                hexadecimal.append(Character.forDigit(valor & 15, 16));
            }
            return hexadecimal.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("No se pudo calcular la huella del respaldo.", ex);
        }
    }

    String beneficiario() {
        return beneficiario;
    }

    String importe() {
        return monto.setScale(2).toPlainString() + " MXN";
    }

    String detalle() {
        return "Monto: " + importe() + "\nBeneficiario: " + beneficiario
                + "\nDescripción: " + descripcion + "\nRespaldo: " + respaldo;
    }

    boolean pendiente() {
        return estado == Estado.PENDIENTE;
    }

    void resolver(Estado decision) {
        if (!pendiente() || decision == Estado.PENDIENTE) {
            throw new IllegalStateException("La orden debe estar pendiente para resolverla.");
        }
        estado = decision;
    }
}
