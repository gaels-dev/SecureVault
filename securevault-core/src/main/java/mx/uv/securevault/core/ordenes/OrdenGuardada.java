package mx.uv.securevault.core.ordenes;

public final class OrdenGuardada {

    public final int idOrden;
    public final int idOperador;
    public final String estado;
    public final boolean datosLegibles;
    public final String monto;
    public final String beneficiario;
    public final String descripcion;
    public final String fechaHora;
    public final byte[] firmaOperador;
    public final Integer idAutorizador;
    public final byte[] firmaAutorizador;
    public final String fechaHoraResolucion;

    OrdenGuardada(int idOrden, int idOperador, String estado, String[] datos, String fechaHora,
            byte[] firmaOperador, Integer idAutorizador, byte[] firmaAutorizador, String fechaHoraResolucion) {
        this.idOrden = idOrden;
        this.idOperador = idOperador;
        this.estado = estado;
        this.datosLegibles = datos != null;
        this.monto = datos == null ? null : datos[0];
        this.beneficiario = datos == null ? null : datos[1];
        this.descripcion = datos == null ? null : datos[2];
        this.fechaHora = fechaHora;
        this.firmaOperador = firmaOperador;
        this.idAutorizador = idAutorizador;
        this.firmaAutorizador = firmaAutorizador;
        this.fechaHoraResolucion = fechaHoraResolucion;
    }
}
