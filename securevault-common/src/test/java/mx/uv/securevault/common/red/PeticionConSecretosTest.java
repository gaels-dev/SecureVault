package mx.uv.securevault.common.red;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PeticionConSecretosTest {
    @Test
    public void conservaUnicodeYEscapaLosCaracteresJson() throws Exception {
        char[] secreto = "áñ\"\\\n\r\t\u0001\ud83d\udd10".toCharArray();
        char[] esperado = secreto.clone();
        JsonObject datos = new JsonObject();
        datos.addProperty("usuario", "persona-prueba");
        byte[] json = null;
        try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.LOGIN, datos)) {
            peticion.agregar("contrasena", secreto);
            json = peticion.serializar();
            MensajeRed recibida = JsonRed.leer(json);
            assertEquals(peticion.getSolicitud().getIdSolicitud(), recibida.getIdSolicitud());
            assertEquals("persona-prueba", recibida.getDatos().get("usuario").getAsString());
            assertArrayEquals(esperado, recibida.getDatos().get("contrasena").getAsString().toCharArray());
        } finally {
            Arrays.fill(esperado, '\0');
            if (json != null) {
                Arrays.fill(json, (byte) 0);
            }
        }
        assertArrayEquals(new char[secreto.length], secreto);
    }

    @Test
    public void admiteDosSecretosSinModificarLaSolicitudDeReferencia() throws Exception {
        try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.VERIFICAR_MFA, new JsonObject())) {
            peticion.agregar("tokenMfa", "referencia-prueba".toCharArray());
            peticion.agregar("codigo", "482913".toCharArray());
            byte[] json = peticion.serializar();
            try {
                JsonObject datos = JsonRed.leer(json).getDatos();
                assertEquals("482913", datos.get("codigo").getAsString());
                assertEquals("referencia-prueba", datos.get("tokenMfa").getAsString());
                assertEquals(0, peticion.getSolicitud().getDatos().size());
            } finally {
                Arrays.fill(json, (byte) 0);
            }
        }
    }

    @Test(expected = IllegalStateException.class)
    public void unaPeticionConsumidaNoPuedeReutilizarse() throws Exception {
        PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.LOGIN, new JsonObject());
        peticion.close();
        peticion.serializar();
    }

    @Test
    public void limpiaElSecretoSiSuUnicodeEsInvalido() throws Exception {
        char[] secreto = {'\ud800'};
        try (PeticionConSecretos peticion = new PeticionConSecretos(TipoAccion.LOGIN, new JsonObject())) {
            peticion.agregar("contrasena", secreto);
            try {
                peticion.serializar();
                fail("Debió rechazar Unicode incompleto");
            } catch (IOException esperado) {
                assertNotNull(esperado);
            }
        }
        assertArrayEquals(new char[1], secreto);
    }
}
