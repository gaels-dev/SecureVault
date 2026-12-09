package mx.uv.securevault.common.seguridad;

import java.security.PrivateKey;
import java.security.PublicKey;
import javax.crypto.SecretKey;

public final class CifradoHibrido {

    private CifradoHibrido() {
    }

    public static byte[] envolverClave(SecretKey claveSesion, PublicKey publicaDestino) {
        byte[] bytes = claveSesion.getEncoded();
        try {
            return CifradorRSA.cifrar(bytes, publicaDestino);
        } finally {
            Memoria.limpiar(bytes);
        }
    }

    public static SecretKey desenvolverClave(byte[] claveEnvuelta, PrivateKey privadaPropia) {
        byte[] bytes = CifradorRSA.descifrar(claveEnvuelta, privadaPropia);
        try {
            return CifradorAES.claveDesdeBytes(bytes.clone());
        } finally {
            Memoria.limpiar(bytes);
        }
    }

    public static Paquete cifrar(byte[] claro, PublicKey publicaDestino) {
        SecretKey clave = CifradorAES.generarClave();
        return new Paquete(envolverClave(clave, publicaDestino), CifradorAES.cifrar(claro, clave));
    }

    public static byte[] descifrar(Paquete paquete, PrivateKey privadaPropia) {
        SecretKey clave = desenvolverClave(paquete.getClaveEnvuelta(), privadaPropia);
        return CifradorAES.descifrar(paquete.getDatosCifrados(), clave);
    }

    public static final class Paquete {

        private final byte[] claveEnvuelta;
        private final byte[] datosCifrados;

        public Paquete(byte[] claveEnvuelta, byte[] datosCifrados) {
            this.claveEnvuelta = claveEnvuelta.clone();
            this.datosCifrados = datosCifrados.clone();
        }

        public byte[] getClaveEnvuelta() {
            return claveEnvuelta.clone();
        }

        public byte[] getDatosCifrados() {
            return datosCifrados.clone();
        }

        public String aTexto() {
            return Codificacion.aBase64(claveEnvuelta) + "." + Codificacion.aBase64(datosCifrados);
        }

        public static Paquete desdeTexto(String texto) {
            int punto = texto.indexOf('.');
            if (punto <= 0 || punto == texto.length() - 1) {
                throw new CriptoException("Paquete híbrido mal formado");
            }
            return new Paquete(Codificacion.desdeBase64(texto.substring(0, punto)),
                    Codificacion.desdeBase64(texto.substring(punto + 1)));
        }
    }
}
