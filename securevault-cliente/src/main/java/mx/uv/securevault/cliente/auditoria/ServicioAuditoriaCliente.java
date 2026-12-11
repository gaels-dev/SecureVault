package mx.uv.securevault.cliente.auditoria;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mx.uv.securevault.cliente.acceso.RolCliente;
import mx.uv.securevault.cliente.acceso.SesionCliente;
import mx.uv.securevault.cliente.configuracion.ConfiguracionCliente;
import mx.uv.securevault.cliente.util.OperacionException;
import mx.uv.securevault.common.red.ClienteSeguro;
import mx.uv.securevault.common.red.PeticionConSecretos;
import mx.uv.securevault.common.red.TipoAccion;
import static mx.uv.securevault.cliente.util.DatosRespuesta.arreglo;
import static mx.uv.securevault.cliente.util.DatosRespuesta.booleano;
import static mx.uv.securevault.cliente.util.DatosRespuesta.comprobar;
import static mx.uv.securevault.cliente.util.DatosRespuesta.enteroLargo;
import static mx.uv.securevault.cliente.util.DatosRespuesta.invalida;
import static mx.uv.securevault.cliente.util.DatosRespuesta.objeto;
import static mx.uv.securevault.cliente.util.DatosRespuesta.texto;
import static mx.uv.securevault.cliente.util.DatosRespuesta.textoOpcional;

/**
 *
 * @author gaels
 */
public final class ServicioAuditoriaCliente {
    private final ClienteSeguro cliente;

    public ServicioAuditoriaCliente() {
        cliente = null;
    }

    public ServicioAuditoriaCliente(ClienteSeguro cliente) {
        this.cliente = cliente;
    }

    public List<RegistroAuditoria> consultar(SesionCliente sesion) throws IOException, OperacionException {
        JsonObject datos = enviar(sesion, TipoAccion.CONSULTAR_BITACORA);
        List<RegistroAuditoria> registros = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (JsonElement elemento : arreglo(datos, "registros")) {
            RegistroAuditoria registro = registro(objeto(elemento));
            if (!ids.add(registro.getId())) {
                throw invalida();
            }
            registros.add(registro);
        }
        return registros;
    }

    public List<ResultadoRegistro> ejecutar(SesionCliente sesion) throws IOException, OperacionException {
        JsonObject datos = enviar(sesion, TipoAccion.EJECUTAR_AUDITORIA);
        List<ResultadoRegistro> resultados = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        try {
            for (JsonElement elemento : arreglo(datos, "registros")) {
                JsonObject fila = objeto(elemento);
                RegistroAuditoria registro = registro(fila);
                if (!ids.add(registro.getId())) {
                    throw invalida();
                }
                resultados.add(new ResultadoRegistro(registro, booleano(fila, "ok"), textoOpcional(fila, "motivo")));
            }
            ids.clear();
            for (JsonElement elemento : arreglo(datos, "ordenes")) {
                JsonObject fila = objeto(elemento);
                long id = enteroLargo(fila, "idOrden");
                if (!ids.add(id)) {
                    throw invalida();
                }
                resultados.add(new ResultadoRegistro(id, texto(fila, "estado"),
                        booleano(fila, "ok"), textoOpcional(fila, "motivo")));
            }
        } catch (IllegalArgumentException ex) {
            throw invalida();
        }
        return resultados;
    }

    private RegistroAuditoria registro(JsonObject datos) throws OperacionException {
        try {
            RegistroAuditoria registro = new RegistroAuditoria(enteroLargo(datos, "id"),
                    Instant.parse(texto(datos, "fechaHora")), texto(datos, "evento"),
                    textoOpcional(datos, "usuario"), textoOpcional(datos, "detalle"));
            return registro;
        } catch (IllegalArgumentException | DateTimeParseException ex) {
            throw invalida();
        }
    }

    private JsonObject enviar(SesionCliente sesion, TipoAccion accion) throws IOException, OperacionException {
        if (sesion == null || sesion.expirada()) {
            throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
        }
        if (sesion.getRol() != RolCliente.OFICIAL_SEGURIDAD) {
            throw new OperacionException("ACCESO_DENEGADO", "Esta operación requiere el rol Oficial de Seguridad.");
        }
        try (PeticionConSecretos peticion = new PeticionConSecretos(accion, new JsonObject())) {
            sesion.autorizar(peticion);
            ClienteSeguro conexion = cliente;
            if (conexion == null) {
                conexion = ConfiguracionCliente.actual().crearConexion();
            }
            JsonObject datos = comprobar(conexion.enviar(peticion));
            return datos;
        } catch (IllegalStateException ex) {
            if (sesion.expirada()) {
                throw new OperacionException("SESION_INVALIDA", "La sesión expiró. Inicia sesión nuevamente.");
            }
            throw new IOException("No se pudo preparar la comunicación segura.", ex);
        }
    }
}
