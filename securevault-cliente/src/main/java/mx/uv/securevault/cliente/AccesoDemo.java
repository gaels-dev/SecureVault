package mx.uv.securevault.cliente;

import java.util.Arrays;
import java.util.Optional;

final class AccesoDemo {
    private AccesoDemo() {
    }

    static Optional<Rol> autenticar(String usuario, char[] contrasenia, char[] codigo) {
        char[] contraseniaDemo = {'d', 'e', 'm', 'o', '1', '2', '3', '4'};
        boolean codigoValido = validarCodigo(codigo);
        try {
            if (!codigoValido || !Arrays.equals(contrasenia, contraseniaDemo)) {
                return Optional.empty();
            }
            for (Rol rol : Rol.values()) {
                if (rol.usuarioDemo.equals(usuario)) {
                    return Optional.of(rol);
                }
            }
            return Optional.empty();
        } finally {
            Arrays.fill(contrasenia, '\0');
            Arrays.fill(contraseniaDemo, '\0');
        }
    }

    static boolean validarCodigo(char[] codigo) {
        char[] codigoDemo = {'1', '2', '3', '4', '5', '6'};
        try {
            return Arrays.equals(codigo, codigoDemo);
        } finally {
            Arrays.fill(codigo, '\0');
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

        String getUsuarioDemo() {
            return usuarioDemo;
        }
    }
}
