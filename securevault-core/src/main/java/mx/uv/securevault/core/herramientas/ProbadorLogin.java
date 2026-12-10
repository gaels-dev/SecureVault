package mx.uv.securevault.core.herramientas;

import com.google.gson.JsonObject;
import java.io.Console;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import mx.uv.securevault.common.red.AutenticacionProxy;
import mx.uv.securevault.common.red.ConexionLocal;
import mx.uv.securevault.common.red.JsonRed;
import mx.uv.securevault.common.red.MensajeRed;
import mx.uv.securevault.common.red.TipoAccion;

public final class ProbadorLogin {

    public static void main(String[] args) throws Exception {
        Console consola = System.console();
        AutenticacionProxy proxy = AutenticacionProxy.desdeEntorno();

        JsonObject login = new JsonObject();
        login.addProperty("usuario", consola.readLine("Usuario: "));
        login.addProperty("contrasena", new String(consola.readPassword("Contraseña: ")));
        String respuesta = enviar(proxy, TipoAccion.LOGIN, login);
        System.out.println(respuesta);

        JsonObject mfa = new JsonObject();
        mfa.addProperty("tokenMfa", consola.readLine("tokenMfa (cópialo de arriba): "));
        mfa.addProperty("codigo", consola.readLine("Código del correo: "));
        System.out.println(enviar(proxy, TipoAccion.VERIFICAR_MFA, mfa));

        JsonObject salir = new JsonObject();
        salir.addProperty("token", consola.readLine("Token para logout: "));
        System.out.println(enviar(proxy, TipoAccion.LOGOUT, salir));
        System.out.println(enviar(proxy, TipoAccion.LOGOUT, salir));
    }

    private static String enviar(AutenticacionProxy proxy, TipoAccion accion, JsonObject datos)
            throws Exception {
        MensajeRed mensaje = new MensajeRed(UUID.randomUUID().toString(), accion, datos);
        try (Socket core = ConexionLocal.conectar(ConexionLocal.PUERTO_CORE, 10_000)) {
            ConexionLocal.TRAMA_PROXY.escribir(core.getOutputStream(),
                    proxy.firmar(JsonRed.escribir(mensaje)));
            return new String(ConexionLocal.TRAMA_JSON.leer(core.getInputStream()),
                    StandardCharsets.UTF_8);
        }
    }
}
