package mx.uv.securevault.consola;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class LimitadorConexiones {

    private static final long SEGUNDO_NS = TimeUnit.SECONDS.toNanos(1);
    private static final long OLVIDAR_NS = TimeUnit.MINUTES.toNanos(1);

    private final int porSegundo;
    private final int simultaneas;
    private final Map<String, Estado> porIp = new HashMap<>();
    private long ultimaLimpieza = System.nanoTime();

    public LimitadorConexiones(int porSegundo, int simultaneas) {
        if (porSegundo < 1 || simultaneas < 1) {
            throw new IllegalArgumentException("Los límites deben ser positivos");
        }
        this.porSegundo = porSegundo;
        this.simultaneas = simultaneas;
    }

    public synchronized boolean admitir(String ip) {
        long ahora = System.nanoTime();
        limpiar(ahora);
        Estado e = porIp.get(ip);
        if (e == null) {
            e = new Estado(ahora);
            porIp.put(ip, e);
        }
        if (ahora - e.inicioVentana >= SEGUNDO_NS) {
            e.inicioVentana = ahora;
            e.enVentana = 0;
        }
        e.ultimoUso = ahora;
        if (e.enVentana >= porSegundo || e.activas >= simultaneas) {
            return false;
        }
        e.enVentana++;
        e.activas++;
        return true;
    }

    public synchronized void liberar(String ip) {
        Estado e = porIp.get(ip);
        if (e != null && e.activas > 0) {
            e.activas--;
            e.ultimoUso = System.nanoTime();
        }
    }

    public synchronized int activas(String ip) {
        Estado e = porIp.get(ip);
        return e == null ? 0 : e.activas;
    }

    private void limpiar(long ahora) {
        if (ahora - ultimaLimpieza < OLVIDAR_NS) {
            return;
        }
        ultimaLimpieza = ahora;
        Iterator<Estado> it = porIp.values().iterator();
        while (it.hasNext()) {
            Estado e = it.next();
            if (e.activas == 0 && ahora - e.ultimoUso > OLVIDAR_NS) {
                it.remove();
            }
        }
    }

    private static final class Estado {
        long inicioVentana;
        int enVentana;
        int activas;
        long ultimoUso;

        Estado(long ahora) {
            inicioVentana = ahora;
            ultimoUso = ahora;
        }
    }
}
