package mx.uv.securevault.cliente;

enum RolCliente {
    OPERADOR("Operador", "FXMLOperador.fxml"),
    SUPERVISOR("Supervisor", "FXMLSupervisor.fxml"),
    OFICIAL_SEGURIDAD("Oficial de Seguridad", "FXMLAuditor.fxml");

    private final String titulo;
    private final String vista;

    RolCliente(String titulo, String vista) {
        this.titulo = titulo;
        this.vista = vista;
    }

    String getTitulo() {
        return titulo;
    }

    String getVista() {
        return vista;
    }
}
