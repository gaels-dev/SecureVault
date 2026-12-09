package mx.uv.securevault.cliente;

import java.util.ArrayList;
import java.util.List;

final class BandejaOrdenesDemo {
    private final List<OrdenDemo> ordenes = new ArrayList<>();
    private final List<RegistroBitacoraDemo> bitacora = new ArrayList<>();

    void agregar(OrdenDemo orden, String usuario) {
        ordenes.add(orden);
        bitacora.add(new RegistroBitacoraDemo(usuario, "Agregar orden", OrdenDemo.Estado.PENDIENTE));
    }

    void resolver(OrdenDemo orden, OrdenDemo.Estado decision, String usuario) {
        orden.resolver(decision);
        bitacora.add(new RegistroBitacoraDemo(usuario, "Resolver orden", decision));
    }

    List<RegistroBitacoraDemo> bitacora() {
        return new ArrayList<>(bitacora);
    }

    List<OrdenDemo> pendientes() {
        List<OrdenDemo> pendientes = new ArrayList<>();
        for (OrdenDemo orden : ordenes) {
            if (orden.pendiente()) {
                pendientes.add(orden);
            }
        }
        return pendientes;
    }
}
