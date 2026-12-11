package mx.uv.securevault.core.config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 *
 * @author lesli
 */
public final class Configuracion {
    private final Properties propiedades = new Properties();
    
    public Configuracion(String ruta) throws IOException{
        try (InputStream entrada = new FileInputStream(ruta)){
            propiedades.load(entrada);
        }
    }
    
    public String texto(String clave){
        String valor = propiedades.getProperty(clave);
        if(valor == null || valor.trim().isEmpty()){
            throw new IllegalStateException("Falta la propiedad: " + clave);
        }
        return valor.trim();
    }
    
    public int entero(String clave){
        return Integer.parseInt(texto(clave));
    }

    public String texto(String clave, String porDefecto) {
        String valor = propiedades.getProperty(clave);
        return valor == null || valor.trim().isEmpty() ? porDefecto : valor.trim();
    }

    public int entero(String clave, int porDefecto, int minimo, int maximo) {
        String valor = propiedades.getProperty(clave);
        if (valor == null || valor.trim().isEmpty()) {
            return porDefecto;
        }
        int numero;
        try {
            numero = Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("La propiedad " + clave + " debe ser un número");
        }
        if (numero < minimo || numero > maximo) {
            throw new IllegalStateException("La propiedad " + clave + " debe estar entre " + minimo + " y " + maximo);
        }
        return numero;
    }
    
    public static String secreto(String variable){
        String valor = System.getenv(variable);
        if(valor == null || valor.isEmpty()){
            throw new IllegalStateException("Falta la variable de retorno: " + variable);
        }
        return valor;
    }
}
