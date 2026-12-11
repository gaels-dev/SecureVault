package mx.uv.securevault.cliente.ordenes;

import static mx.uv.securevault.cliente.util.DatosRespuesta.arreglo;
import static mx.uv.securevault.cliente.util.DatosRespuesta.comprobar;
import static mx.uv.securevault.cliente.util.DatosRespuesta.entero;
import static mx.uv.securevault.cliente.util.DatosRespuesta.invalida;
import static mx.uv.securevault.cliente.util.DatosRespuesta.objeto;
import static mx.uv.securevault.cliente.util.DatosRespuesta.texto;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.configuracion.ConfiguracionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.PeticionConSecretos;
import mx.uv.securevault.common.red.RespuestaRed;
import mx.uv.securevault.common.red.TipoAccion;
import mx.uv.securevault.common.seguridad.Memoria;

/**
 *
 * @author gaels
 */
public final class ServicioSupervisorCliente {
    private final ClienteSeguro cliente;

    public ServicioSupervisorCliente() {
        cliente = null;
    }

    public ServicioSupervisorCliente(ClienteSeguro cliente) {
        this.cliente = cliente;
    }

    public List<OrdenSupervisor> listar(SesionCliente sesion) throws IOException, OperacionException {
        JsonObject datos = enviar(sesion, TipoAccion.LISTAR_ORDENES, new JsonObject());
        List<OrdenSupervisor> ordenes = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        try {
            for (JsonElement elemento : arreglo(datos, "ordenes")) {
                JsonObject fila = objeto(elemento);
                int id = entero(fila, "idOrden");
                if (!ids.add(id)) {
                    throw invalida();
                }
                OrdenSupervisor orden = new OrdenSupervisor(id, texto(fila, "operador"));
                orden.completarResumen(texto(fila, "monto"), texto(fila, "beneficiario"), fecha(fila));
                orden.establecerEstado(texto(fila, "estado"));
                ordenes.add(orden);
            }
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw invalida();
        }
        return ordenes;
    }

    public OrdenSupervisor detalle(SesionCliente sesion, int idOrden)
            throws IOException, OperacionException {
        JsonObject peticion = new JsonObject();
        peticion.addProperty("idOrden", idOrden);
        JsonObject datos = enviar(sesion, TipoAccion.DETALLE_ORDEN, peticion);
        try {
            if (idOrden < 1 || entero(datos, "idOrden") != idOrden) {
                throw invalida();
            }
            OrdenSupervisor orden = new OrdenSupervisor(idOrden, entero(datos, "idOperador"),
                    texto(datos, "operador"));
            DatosOrden valores = new DatosOrden(texto(datos, "monto"), texto(datos, "beneficiario"),
                    texto(datos, "descripcion"));
            orden.completar(valores, fecha(datos), texto(datos, "estado"));
            orden.establecerDocumentos(documentos(datos));
            comprobarFirma(orden, datos);
            return orden;
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw invalida();
        }
    }

    public byte[] descargar(SesionCliente sesion, DocumentoOrden documento)
            throws IOException, OperacionException {
        if (documento == null) {
            throw new OperacionException("DATOS_INVALIDOS", "Selecciona un documento.");
        }
        JsonObject peticion = new JsonObject();
        peticion.addProperty("idDocumento", documento.getId());
        JsonObject datos = enviar(sesion, TipoAccion.DESCARGAR_DOCUMENTO, peticion);
        byte[] contenido = null;
        boolean valido = false;
        try {
            String tipo = extension(texto(datos, "tipo"));
            if (entero(datos, "idDocumento") != documento.getId()
                    || !documento.getNombre().endsWith("." + tipo)) {
                throw invalida();
            }
            String base64 = texto(datos, "contenido", 4 * ((DocumentoRespaldo.MAXIMO_BYTES + 2) / 3));
            contenido = Base64.getDecoder().decode(base64);
            documento.comprobar(contenido);
            valido = true;
            return contenido;
        } catch (IllegalArgumentException ex) {
            throw invalida();
        } finally {
            if (!valido) {
                Memoria.limpiar(contenido);
            }
        }
    }

    private List<DocumentoOrden> documentos(JsonObject datos) throws OperacionException {
        List<DocumentoOrden> documentos = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        JsonArray arreglo = arreglo(datos, "documentos");
        if (arreglo.size() < 1 || arreglo.size() > 5) {
            throw invalida();
        }
        for (JsonElement elemento : arreglo) {
            JsonObject doc = objeto(elemento);
            int id = entero(doc, "idDocumento");
            if (!ids.add(id)) {
                throw invalida();
            }
            String nombre = "documento-" + id + "." + extension(texto(doc, "tipo"));
            documentos.add(new DocumentoOrden(id, nombre, entero(doc, "tamano"), texto(doc, "sha256")));
        }
        return documentos;
    }

    private void comprobarFirma(OrdenSupervisor orden, JsonObject datos) throws OperacionException {
        JsonElement valida = datos.get("firmaOperadorValida");
        if (valida == null || !valida.isJsonPrimitive() || !valida.getAsJsonPrimitive().isBoolean()) {
            throw invalida();
        }
        if (valida.getAsBoolean()) {
            byte[] firma = Base64.getDecoder().decode(texto(datos, "firmaOperador"));
            try {
                orden.establecerFirmaVerificada(firma);
            } finally {
                Memoria.limpiar(firma);
            }
        } else {
            orden.establecerFirmaInvalida(texto(datos, "motivoFirma"));
        }
    }

    private JsonObject enviar(SesionCliente sesion, TipoAccion accion, JsonObject datos)
            throws IOException, OperacionException {
        comprobarSesion(sesion);
        try (PeticionConSecretos peticion = new PeticionConSecretos(accion, datos)) {
            sesion.autorizar(peticion);
            ClienteSeguro conexion = cliente;
            if (conexion == null) {
                conexion = ConfiguracionCliente.actual().crearConexion();
            }
            RespuestaRed respuesta = conexion.enviar(peticion);
            return comprobar(respuesta);
        } catch (IllegalStateException ex) {
            throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
        }
    }

    private void comprobarSesion(SesionCliente sesion) throws OperacionException {
        if (sesion == null || sesion.expirada()) {
            throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
        }
        if (sesion.getRol() != RolCliente.SUPERVISOR) {
            throw new OperacionException("ACCESO_DENEGADO", "Esta consulta requiere el rol Supervisor.");
        }
    }

    private static Instant fecha(JsonObject datos) throws OperacionException {
        Instant fecha = LocalDateTime.parse(texto(datos, "fechaHora").replace(' ', 'T'))
                .toInstant(ZoneOffset.UTC);
        return fecha;
    }

    private static String extension(String tipo) throws OperacionException {
        if (!("PDF".equals(tipo) || "JPG".equals(tipo) || "JPEG".equals(tipo) || "PNG".equals(tipo))) {
            throw invalida();
        }
        return tipo.toLowerCase(java.util.Locale.ROOT);
    }

}
