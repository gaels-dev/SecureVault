package mx.uv.securevault.cliente.ordenes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class SolicitudOrden implements AutoCloseable {
    private static final DateTimeFormatter FORMATO = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);
    private final String idSolicitud;
    private String fechaHora;
    private final int operadorId;
    private final DatosOrden datos;
    private final List<DocumentoRespaldo> documentos;
    private final List<byte[]> contenidos = new ArrayList<>();
    private byte[] firma;
    private boolean cerrada;

    public SolicitudOrden(int operadorId, DatosOrden datos, List<DocumentoRespaldo> documentos) {
        if (operadorId <= 0 || datos == null) {
            throw new IllegalArgumentException("Se necesita una sesión de Operador válida.");
        }
        if (documentos == null || documentos.isEmpty() || documentos.size() > 5 || documentos.contains(null)) {
            throw new IllegalArgumentException("Selecciona entre uno y cinco documentos.");
        }
        this.operadorId = operadorId;
        this.idSolicitud = UUID.randomUUID().toString();
        this.fechaHora = FORMATO.format(Instant.now());
        this.datos = datos;
        this.documentos = new ArrayList<>(documentos);
        try {
            for (DocumentoRespaldo documento : documentos) {
                contenidos.add(documento.consumirContenido());
            }
        } catch (RuntimeException ex) {
            close();
            throw ex;
        } finally {
            for (DocumentoRespaldo documento : documentos) {
                documento.close();
            }
        }
    }

    public synchronized void prepararFirma() {
        comprobarAbierta();
        if (firma != null) {
            throw new IllegalStateException("La solicitud ya está firmada; conserva su contenido para el envío.");
        }
        fechaHora = FORMATO.format(Instant.now());
    }

    public synchronized void establecerFirma(byte[] firma) {
        comprobarAbierta();
        if (firma == null || firma.length == 0 || this.firma != null || contenidos.isEmpty()) {
            throw new IllegalArgumentException("Prepara los documentos antes de firmar la solicitud.");
        }
        this.firma = firma.clone();
    }

    synchronized JsonObject datosRegistro() {
        comprobarAbierta();
        if (firma == null) {
            throw new IllegalStateException("Firma la solicitud antes de enviarla.");
        }
        JsonObject registro = new JsonObject();
        registro.addProperty("monto", datos.getMonto());
        registro.addProperty("beneficiario", datos.getBeneficiario());
        registro.addProperty("descripcion", datos.getDescripcion());
        registro.addProperty("fechaHora", fechaHora);
        JsonArray respaldos = new JsonArray();
        for (byte[] contenido : contenidos) {
            respaldos.add(Base64.getEncoder().encodeToString(contenido));
        }
        registro.add("documentos", respaldos);
        registro.addProperty("firma", Base64.getEncoder().encodeToString(firma));
        return registro;
    }

    int getOperadorId() {
        return operadorId;
    }

    public static List<DocumentoRespaldo> leerDocumentos(List<File> archivos) throws IOException {
        if (archivos == null || archivos.isEmpty() || archivos.size() > 5) {
            throw new IllegalArgumentException("Selecciona entre uno y cinco documentos.");
        }
        List<DocumentoRespaldo> documentos = new ArrayList<>();
        List<java.nio.file.Path> rutas = new ArrayList<>();
        try {
            for (File archivo : archivos) {
                java.nio.file.Path ruta = archivo.toPath().toRealPath();
                for (java.nio.file.Path anterior : rutas) {
                    if (java.nio.file.Files.isSameFile(anterior, ruta)) {
                        throw new IllegalArgumentException("No agregues el mismo respaldo más de una vez.");
                    }
                }
                rutas.add(ruta);
                documentos.add(DocumentoRespaldo.leer(ruta));
            }
        } catch (IOException | RuntimeException ex) {
            for (DocumentoRespaldo documento : documentos) {
                documento.close();
            }
            throw ex;
        }
        return documentos;
    }

    public synchronized byte[] datosParaFirma() {
        comprobarAbierta();
        StringBuilder hashes = new StringBuilder();
        for (DocumentoRespaldo documento : documentos) {
            if (hashes.length() > 0) {
                hashes.append(',');
            }
            hashes.append(documento.getHash());
        }
        String cadena = operadorId + "|" + datos.getMonto() + "|" + datos.getBeneficiario()
                + "|" + datos.getDescripcion() + "|" + fechaHora + "|" + hashes;
        byte[] contenido = cadena.getBytes(StandardCharsets.UTF_8);
        return contenido;
    }

    public String resumen() {
        StringBuilder texto = new StringBuilder("Monto: " + datos.getMonto() + " MXN\nBeneficiario: "
                + datos.getBeneficiario() + "\nDescripción: " + datos.getDescripcion()
                + "\nFecha de revisión (UTC): " + fechaHora + "\nRespaldos:");
        for (DocumentoRespaldo documento : documentos) {
            texto.append("\n- ").append(documento);
        }
        texto.append("\n\nRevisión local; la orden todavía no se ha enviado ni registrado.");
        String resumen = texto.toString();
        return resumen;
    }

    public synchronized String getFechaHora() {
        return fechaHora;
    }

    public String getIdSolicitud() {
        return idSolicitud;
    }

    public synchronized boolean estaFirmada() {
        boolean firmada = !cerrada && firma != null;
        return firmada;
    }

    public synchronized void descartarFirma() {
        Memoria.limpiar(firma);
        firma = null;
    }

    private void comprobarAbierta() {
        if (cerrada) {
            throw new IllegalStateException("La solicitud ya fue descartada.");
        }
    }

    @Override
    public synchronized void close() {
        for (byte[] contenido : contenidos) {
            Memoria.limpiar(contenido);
        }
        contenidos.clear();
        descartarFirma();
        cerrada = true;
    }
}
