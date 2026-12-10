package mx.uv.securevault.common.red;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ControlRepeticiones {

    private final long ventanaMs;
    private final Map<String, Long> noncesVistos = new ConcurrentHashMap<>();

    public ControlRepeticiones(long ventanaMs) {
        if (ventanaMs < 1) {
            throw new IllegalArgumentException("La ventana debe ser positiva");
        }
        this.ventanaMs = ventanaMs;
    }

    public void verificar(long marcaTiempo, String nonce) throws IOException {
        long ahora = System.currentTimeMillis();
        if (Math.abs(ahora - marcaTiempo) > ventanaMs) {
            throw new IOException("Petición fuera de tiempo");
        }
        noncesVistos.values().removeIf(visto -> ahora - visto > ventanaMs);
        if (noncesVistos.putIfAbsent(nonce, ahora) != null) {
            throw new IOException("Petición repetida");
        }
    }
}
