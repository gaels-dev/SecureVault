package mx.uv.securevault.cliente.util;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.TableColumn;
import javafx.util.Callback;

/**
 *
 * @author gaels
 */
public final class ColumnasVista {
    private static final DateTimeFormatter UTC = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    private ColumnasVista() {
    }

    public static <T> void texto(TableColumn<T, String> columna, Function<T, String> valor) {
        columna.setCellValueFactory(new Callback<TableColumn.CellDataFeatures<T, String>, ObservableValue<String>>() {
            @Override
            public ObservableValue<String> call(TableColumn.CellDataFeatures<T, String> celda) {
                ReadOnlyStringWrapper contenido = new ReadOnlyStringWrapper(valor.apply(celda.getValue()));
                return contenido;
            }
        });
    }

    public static String fecha(Instant fecha) {
        String texto = UTC.format(fecha);
        return texto;
    }
}
