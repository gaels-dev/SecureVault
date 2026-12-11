package mx.uv.securevault.core.autenticacion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public final class GestorCodigosMfa {

    public static final int VIGENCIA_SEGUNDOS = 120;
    private static final int MAX_INTENTOS = 3;

    private final SecureRandom aleatorio = new SecureRandom();
    private final Map<Integer, Pendiente> pendientes = new HashMap<>();

    public static final class Emitido {
        public final String tokenMfa;
        public final String codigo;

        Emitido(String tokenMfa, String codigo) {
            this.tokenMfa = tokenMfa;
            this.codigo = codigo;
        }
    }

    public synchronized Emitido emitir(int idUsuario, String proposito) {
        String codigo = String.format("%06d", aleatorio.nextInt(1_000_000));
        byte[] bytes = new byte[32];
        aleatorio.nextBytes(bytes);
        String tokenMfa = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long expira = System.currentTimeMillis() + VIGENCIA_SEGUNDOS * 1000L;
        pendientes.put(idUsuario, new Pendiente(tokenMfa, proposito, codigo, expira));
        return new Emitido(tokenMfa, codigo);
    }

    public synchronized void cancelar(int idUsuario) {
        pendientes.remove(idUsuario);
    }

    public synchronized void verificar(int idUsuario, String tokenMfa, String proposito, String codigo)
            throws AutenticacionException {
        Pendiente p = pendientes.get(idUsuario);
        if (p == null || p.expira < System.currentTimeMillis()) {
            pendientes.remove(idUsuario);
            throw new AutenticacionException("CODIGO_EXPIRADO", "El código expiró. Solicita uno nuevo");
        }
        if (!iguales(p.tokenMfa, tokenMfa) || !p.proposito.equals(proposito) || !iguales(p.codigo, codigo)) {
            p.intentos--;
            if (p.intentos <= 0) {
                pendientes.remove(idUsuario);
                throw new AutenticacionException("CODIGO_EXPIRADO", "Demasiados intentos. Solicita un código nuevo");
            }
            throw new AutenticacionException("CODIGO_INVALIDO",
                    "Código incorrecto. Intentos restantes: " + p.intentos);
        }
        pendientes.remove(idUsuario);
    }

    private static boolean iguales(String esperado, String recibido) {
        return recibido != null && MessageDigest.isEqual(
                esperado.getBytes(StandardCharsets.UTF_8), recibido.getBytes(StandardCharsets.UTF_8));
    }

    private static final class Pendiente {
        final String tokenMfa;
        final String proposito;
        final String codigo;
        final long expira;
        int intentos = MAX_INTENTOS;

        Pendiente(String tokenMfa, String proposito, String codigo, long expira) {
            this.tokenMfa = tokenMfa;
            this.proposito = proposito;
            this.codigo = codigo;
            this.expira = expira;
        }
    }
}
