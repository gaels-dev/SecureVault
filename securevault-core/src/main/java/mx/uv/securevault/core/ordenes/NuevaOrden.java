package mx.uv.securevault.core.ordenes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.security.GeneralSecurityException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import mx.uv.securevault.core.dominio.DatoInvalidoException;
import mx.uv.securevault.core.dominio.Documento;
import mx.uv.securevault.core.dominio.ListaDocumentos;
import mx.uv.securevault.core.dominio.Monto;
import mx.uv.securevault.core.dominio.TextoSeguro;
import mx.uv.securevault.core.seguridad.VerificadorFirmas;

/**
 *
 * @author leslie
 */
public final class NuevaOrden {

    private static final DateTimeFormatter FORMATO_FECHA
            = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final long MINUTOS_TOLERANCIA = 10;

    private final Monto monto;
    private final TextoSeguro beneficiario;
    private final TextoSeguro descripcion;
    private final String fechaHora;
    private final byte[] firma;
    private final ListaDocumentos documentos;
    private final List<String> hashes;

    private NuevaOrden(Monto monto, TextoSeguro beneficiario, TextoSeguro descripcion, String fechaHora,
            byte[] firma, ListaDocumentos documentos, List<String> hashes) {
        this.monto = monto;
        this.beneficiario = beneficiario;
        this.descripcion = descripcion;
        this.fechaHora = fechaHora;
        this.firma = firma;
        this.documentos = documentos;
        this.hashes = Collections.unmodifiableList(hashes);
    }

    public static NuevaOrden desdeJson(JsonObject d) throws DatoInvalidoException, GeneralSecurityException {
        Monto monto = new Monto(CamposJson.texto(d, "monto"));
        TextoSeguro beneficiario = TextoSeguro.beneficiario(CamposJson.texto(d, "beneficiario"));
        TextoSeguro descripcion = TextoSeguro.descripcion(CamposJson.texto(d, "descripcion"));
        String fechaHora = validarFecha(CamposJson.texto(d, "fechaHora"));
        byte[] firma = CamposJson.base64(CamposJson.texto(d, "firma"), "firma");
        ListaDocumentos docs = leerDocumentos(d);

        List<String> hashes = new ArrayList<>();
        for (Documento doc : docs.getDocumentos()) {
            hashes.add(VerificadorFirmas.sha256Hex(doc.getContenido()));
        }
        return new NuevaOrden(monto, beneficiario, descripcion, fechaHora, firma, docs, hashes);
    }

    public String cadenaFirmada(int idOperador) {
        return cadena(idOperador, monto.paraFirma(), beneficiario.getValor(), descripcion.getValor(),
                fechaHora, hashes);
    }

    static String cadena(int idOperador, String monto, String beneficiario, String descripcion,
            String fechaHora, List<String> hashes) {
        return idOperador + "|" + monto + "|" + beneficiario + "|" + descripcion + "|" + fechaHora
                + "|" + String.join(",", hashes);
    }

    static String validarFecha(String f) throws DatoInvalidoException {
        LocalDateTime fecha;
        try {
            fecha = LocalDateTime.parse(f, FORMATO_FECHA);
        } catch (DateTimeParseException e) {
            throw new DatoInvalidoException("Fecha con formato inválido");
        }
        LocalDateTime ahora = LocalDateTime.now(ZoneOffset.UTC);
        if (fecha.isBefore(ahora.minusMinutes(MINUTOS_TOLERANCIA))
                || fecha.isAfter(ahora.plusMinutes(MINUTOS_TOLERANCIA))) {
            throw new DatoInvalidoException("La fecha de la orden no es actual");
        }
        return f;
    }

    private static ListaDocumentos leerDocumentos(JsonObject d) throws DatoInvalidoException {
        JsonElement e = d.get("documentos");
        if (e == null || !e.isJsonArray()) {
            throw new DatoInvalidoException("Faltan los documentos");
        }
        List<Documento> lista = new ArrayList<>();
        for (JsonElement item : e.getAsJsonArray()) {
            if (!item.isJsonPrimitive()) {
                throw new DatoInvalidoException("Documento con formato inválido");
            }
            lista.add(new Documento(CamposJson.base64(item.getAsString(), "documento")));
        }
        return new ListaDocumentos(lista);
    }

    public Monto getMonto() {
        return monto;
    }

    public TextoSeguro getBeneficiario() {
        return beneficiario;
    }

    public TextoSeguro getDescripcion() {
        return descripcion;
    }

    public String getFechaHora() {
        return fechaHora;
    }

    public byte[] getFirma() {
        return Arrays.copyOf(firma, firma.length);
    }

    public ListaDocumentos getDocumentos() {
        return documentos;
    }

    public List<String> getHashes() {
        return hashes;
    }
}
