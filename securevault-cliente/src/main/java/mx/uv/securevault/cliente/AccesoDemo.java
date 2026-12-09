package mx.uv.securevault.cliente;

import java.util.Arrays;
import java.util.Optional;

final class AccesoDemo {
    private AccesoDemo() {
    }

    static Optional<Rol> autenticar(String usuario, char[] contrasena, char[] codigo) {
        char[] contraseniaDemo = {'d', 'e', 'm', 'o', '1', '2', '3', '4'};
        char[] codigoDemo = {'1', '2', '3', '4', '5', '6'};
        try {
            if (!Arrays.equals(contrasena, contraseniaDemo) || !Arrays.equals(codigo, codigoDemo)) {
                return Optional.empty();
            }
            return Arrays.stream(Rol.values()).filter(rol -> rol.usuarioDemo.equals(usuario)).findFirst();
        } finally {
            Arrays.fill(contrasena, '\0');
            Arrays.fill(codigo, '\0');
            Arrays.fill(contraseniaDemo, '\0');
            Arrays.fill(codigoDemo, '\0');
        }
    }

    enum Rol {
        OPERADOR("operador1", "Operador"),
        SUPERVISOR("supervisor1", "Supervisor"),
        OFICIAL_SEGURIDAD("oficial1", "Auditor");

        private final String usuarioDemo;
        private final String titulo;

        Rol(String usuarioDemo, String titulo) {
            this.usuarioDemo = usuarioDemo;
            this.titulo = titulo;
        }

        String getTitulo() {
            return titulo;
        }
    }
}
