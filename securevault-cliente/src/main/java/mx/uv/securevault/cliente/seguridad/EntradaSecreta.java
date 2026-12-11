package mx.uv.securevault.cliente.seguridad;

import java.util.Arrays;

/**
 *
 * @author gaels
 */
public final class EntradaSecreta {
    private final char[] caracteres;
    private int longitud;

    public EntradaSecreta(int capacidad) {
        caracteres = new char[capacidad];
    }

    public void agregar(char caracter) {
        if (longitud < caracteres.length) {
            caracteres[longitud++] = caracter;
        }
    }

    public void borrarUltimo() {
        if (longitud > 0) {
            caracteres[--longitud] = '\0';
        }
    }

    public char[] consumir() {
        char[] copia = Arrays.copyOf(caracteres, longitud);
        limpiar();
        return copia;
    }

    public void limpiar() {
        Arrays.fill(caracteres, '\0');
        longitud = 0;
    }

    public String mascara() {
        char[] puntos = new char[longitud];
        Arrays.fill(puntos, '\u2022');
        return new String(puntos);
    }
}
