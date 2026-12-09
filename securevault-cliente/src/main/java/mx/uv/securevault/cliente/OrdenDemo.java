package mx.uv.securevault.cliente;

import java.math.BigDecimal;

final class OrdenDemo {
    enum Estado { PENDIENTE, APROBADA, RECHAZADA }

    private final BigDecimal monto;
    private final String beneficiario;
    private final String descripcion;
    private final String respaldo;
    private Estado estado = Estado.PENDIENTE;

    OrdenDemo(BigDecimal monto, String beneficiario, String descripcion, String respaldo) {
        this.monto = monto;
        this.beneficiario = beneficiario;
        this.descripcion = descripcion;
        this.respaldo = respaldo;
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
