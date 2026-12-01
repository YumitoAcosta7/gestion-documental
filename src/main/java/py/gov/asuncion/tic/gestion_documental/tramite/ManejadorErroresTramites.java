package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.NoSuchElementException;

// Lo inexistente (o ajeno) se responde con 404 y lo prohibido con 403, con una página propia,
// sin detalles internos. Solo para los controladores de trámites.
@ControllerAdvice(assignableTypes = {PortalController.class, VerificacionController.class, TramiteInternoController.class,
        ConfiguracionTramitesController.class, AuditoriaController.class})
public class ManejadorErroresTramites {

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String noEncontrado() {
        return "portal/no-encontrado";
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String prohibido() {
        return "portal/no-encontrado";
    }
}
