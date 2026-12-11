package mx.uv.securevault.cliente;

final class DocumentoOrden {
    private final int id;
    private final String nombre;
    private final long tamanio;
    private final String hash;

    DocumentoOrden(int id, String nombre, long tamanio, String hash) {
        if (id <= 0 || nombre == null || nombre.trim().isEmpty() || nombre.contains("/")
                || nombre.contains("\\") || nombre.contains("\0") || nombre.equals(".") || nombre.equals("..")) {
            throw new IllegalArgumentException("El documento no tiene un identificador o nombre válido.");
        }
        if (tamanio < 1 || tamanio > DocumentoRespaldo.MAXIMO_BYTES
                || hash == null || !hash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("El documento no tiene un tamaño o huella válidos.");
        }
        this.id = id;
        this.nombre = nombre;
        this.tamanio = tamanio;
        this.hash = hash;
    }

    int getId() {
        return id;
    }

    String getNombre() {
        return nombre;
    }

    long getTamanio() {
        return tamanio;
    }

    String getTamanioTexto() {
        String texto = tamanio + " bytes";
        return texto;
    }

    String getHash() {
        return hash;
    }
}
