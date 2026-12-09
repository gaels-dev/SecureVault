package mx.uv.securevault.cliente;

import java.util.Arrays;

final class EntradaSecreta {
    private final char[] caracteres;
    private int longitud;

    EntradaSecreta(int capacidad) {
        caracteres = new char[capacidad];
    }

    void agregar(char caracter) {
        if (longitud < caracteres.length) {
            caracteres[longitud++] = caracter;
        }
    }

    void borrarUltimo() {
        if (longitud > 0) {
            caracteres[--longitud] = '\0';
        }
    }

    char[] consumir() {
        char[] copia = Arrays.copyOf(caracteres, longitud);
        limpiar();
        return copia;
    }

    void limpiar() {
        Arrays.fill(caracteres, '\0');
        longitud = 0;
    }

    String mascara() {
        char[] puntos = new char[longitud];
        Arrays.fill(puntos, '\u2022');
        return new String(puntos);
    }
}
