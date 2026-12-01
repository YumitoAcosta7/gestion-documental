package py.gov.asuncion.tic.gestion_documental.tramite;

// Estados de una solicitud del portal (docs/diseno-piloto-portal-tramites.md §2)
public enum EstadoSolicitud {
    PENDIENTE_PAGO("Pendiente de pago"),
    PRESENTADA("Presentada, en verificación de requisitos"),
    OBSERVADA("Observada: esperando su respuesta"),
    EN_TRAMITE("En trámite"),
    FINALIZADA("Finalizada"),
    RECHAZADA("No admitida"),
    DESISTIDA("Desistida");

    private final String descripcion;

    EstadoSolicitud(String descripcion) {
        this.descripcion = descripcion;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public boolean esAbierta() {
        return this == PENDIENTE_PAGO || this == PRESENTADA || this == OBSERVADA || this == EN_TRAMITE;
    }
}
