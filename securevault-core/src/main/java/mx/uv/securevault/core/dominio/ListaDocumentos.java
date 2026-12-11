package mx.uv.securevault.core.dominio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 *
 * @author leslie
 */
public class ListaDocumentos {

    private final List<Documento> documentos;

    public ListaDocumentos(List<Documento> lista) throws DatoInvalidoException {
        if (lista == null || lista.isEmpty() || lista.size() > 5) {
            throw new DatoInvalidoException("Se requieren de 1 a 5 documentos");
        }
        this.documentos = Collections.unmodifiableList(new ArrayList<>(lista));
    }

    public List<Documento> getDocumentos() {
        return documentos;
    }
}
