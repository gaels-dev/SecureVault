package mx.uv.securevault.core.autenticacion;

import java.util.Properties;
import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import mx.uv.securevault.core.config.Configuracion;

/**
 *
 * @author leslie
 */
public final class ServicioCorreo {

    private final String remitente;
    private final Session sesion;

    public ServicioCorreo(Configuracion config) {
        this.remitente = config.texto("correo.remitente");
        final String contrasena = Configuracion.secreto("SECUREVAULT_CORREO_CONTRASENA");
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.ssl.protocols", "TLSv1.2");
        props.put("mail.smtp.ssl.checkserveridentity", "true");
        props.put("mail.smtp.host", "smtp.gmail.com");
        props.put("mail.smtp.port", "587");
        props.put("mail.smtp.connectiontimeout", "4000");
        props.put("mail.smtp.timeout", "4000");
        props.put("mail.smtp.writetimeout", "4000");
        this.sesion = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(remitente, contrasena);
            }
        });
    }

    public void enviarCodigo(String destino, String codigo) throws AutenticacionException {
        try {
            MimeMessage mensaje = new MimeMessage(sesion);
            mensaje.setFrom(new InternetAddress(remitente));
            mensaje.setRecipients(Message.RecipientType.TO, InternetAddress.parse(destino));
            mensaje.setSubject("Código de verificación SecureVault");
            mensaje.setText("Tu código es: " + codigo + "\nVence en 2 minutos. "
                    + "Si no fuiste tú, avisa al oficial de seguridad.");
            Transport.send(mensaje);
        } catch (MessagingException e) {
            System.err.println("No se pudo enviar el código MFA");
            throw new AutenticacionException("CORREO_NO_ENVIADO",
                    "No se pudo enviar el código de verificación. Intenta de nuevo");
        }
    }
}
