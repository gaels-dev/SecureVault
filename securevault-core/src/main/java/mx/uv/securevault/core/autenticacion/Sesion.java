
package mx.uv.securevault.core.autenticacion;

/**
 *
 * @author leslie
 */
public final class Sesion {
    private final int idUsuario;
    private final String usuario;
    private final String rol;
    private final String jti;
    private final long expira;

    Sesion(int idUsuario, String usuario, String rol, String jti, long expira) {
        this.idUsuario = idUsuario;
        this.usuario = usuario;
        this.rol = rol;
        this.jti = jti;
        this.expira = expira;
    }

    public int getIdUsuario() { return idUsuario; }
    public String getUsuario() { return usuario; }
    public String getRol() { return rol; }
    public String getJti() { return jti; }
    public long getExpira() { return expira; }
}