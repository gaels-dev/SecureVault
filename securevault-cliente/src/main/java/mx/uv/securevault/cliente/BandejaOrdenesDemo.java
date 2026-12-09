package mx.uv.securevault.cliente;

import java.util.ArrayList;
import java.util.List;

final class BandejaOrdenesDemo {
    private final List<OrdenDemo> ordenes = new ArrayList<>();

    void agregar(OrdenDemo orden) {
        ordenes.add(orden);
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
