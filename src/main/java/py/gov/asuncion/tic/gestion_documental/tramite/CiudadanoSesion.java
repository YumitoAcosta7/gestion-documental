package py.gov.asuncion.tic.gestion_documental.tramite;

import java.io.Serializable;

// Contribuyente identificado en el portal: es el "principal" de la sesión del portal (ROLE_CIUDADANO)
public record CiudadanoSesion(Long id, String documento, String nombre) implements Serializable {

    @Override
    public String toString() {
        return documento;
    }
}
