package mx.uv.securevault.consola;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.TipoAccion;

public final class ReportadorEventos {

    public static final String PING_DE_LA_MUERTE = "PING_DE_LA_MUERTE";
    public static final String EXCESO_PETICIONES = "EXCESO_PETICIONES";
    public static final String TRAMA_INVALIDA = "TRAMA_INVALIDA";
    public static final String CANAL_INVALIDO = "CANAL_INVALIDO";

    private static final int MAX_DETALLE = 300;
    private static final int MAX_ORIGEN = 64;
    private static final int EN_COLA = 100;
    private static final int MAX_RECIENTES = 1000;

    public interface Enviador {
        void enviar(MensajeRed evento) throws IOException;
    }

    private final long agruparMs;
    private final Enviador enviador;
    private final Map<String, Registro> recientes = new HashMap<>();
    private final ThreadPoolExecutor hilo = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(EN_COLA), tarea -> {
                Thread t = new Thread(tarea, "proxy-eventos");
                t.setDaemon(true);
                return t;
            }, new ThreadPoolExecutor.DiscardPolicy());

    public ReportadorEventos(long agruparMs, Enviador enviador) {
        this.agruparMs = agruparMs;
        this.enviador = enviador;
    }

    public void reportar(String tipo, String origen, String detalle) {
        int similares;
        synchronized (this) {
            long ahora = System.currentTimeMillis();
            limpiar(ahora);
            String clave = tipo + "|" + origen;
            Registro anterior = recientes.get(clave);
            if (anterior != null && ahora - anterior.envio < agruparMs) {
                anterior.suprimidos++;
                return;
            }
            similares = anterior == null ? 0 : anterior.suprimidos;
            recientes.put(clave, new Registro(ahora));
        }

        String texto = limpio(detalle, "sin detalle");
        if (similares > 0) {
            texto = texto + " (+" + similares + " similares desde el aviso anterior)";
        }
        JsonObject datos = new JsonObject();
        datos.addProperty("tipo", tipo);
        datos.addProperty("origen", recortar(limpio(origen, "desconocido"), MAX_ORIGEN));
        datos.addProperty("detalle", recortar(texto, MAX_DETALLE));
        MensajeRed evento = new MensajeRed(UUID.randomUUID().toString(), TipoAccion.EVENTO_SEGURIDAD, datos);
        try {
            hilo.execute(() -> {
                try {
                    enviador.enviar(evento);
                } catch (IOException ex) {
                    System.err.println("No se pudo reportar " + tipo + " a Core: " + ex.getMessage());
                }
            });
        } catch (RejectedExecutionException ex) {
            System.err.println("Se descartó el reporte " + tipo + ": cola llena");
        }
    }

    private void limpiar(long ahora) {
        if (recientes.size() < MAX_RECIENTES) {
            return;
        }
        Iterator<Registro> it = recientes.values().iterator();
        while (it.hasNext()) {
            if (ahora - it.next().envio > agruparMs) {
                it.remove();
            }
        }
    }

    private static String limpio(String texto, String siVacio) {
        String t = texto == null ? "" : texto.replaceAll("[\\r\\n\\t|]", " ").trim();
        return t.isEmpty() ? siVacio : t;
    }

    private static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private static final class Registro {
        final long envio;
        int suprimidos;

        Registro(long envio) {
            this.envio = envio;
        }
    }
}
