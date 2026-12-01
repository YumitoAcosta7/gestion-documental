package py.gov.asuncion.tic.gestion_documental.tramite;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// Pasarela de prueba: una página del propio portal con los botones "Pagar" y "Cancelar".
// Solo existe con app.portal.pago=simulado. NUNCA en producción.
@Component
@ConditionalOnProperty(name = "app.portal.pago", havingValue = "simulado")
public class PasarelaSimulada implements PasarelaPago {

    private static final Logger log = LoggerFactory.getLogger(PasarelaSimulada.class);

    public PasarelaSimulada() {
        log.warn("PASARELA DE PAGO SIMULADA ACTIVA (app.portal.pago=simulado): no usar en producción");
    }

    @Override
    public String proveedor() {
        return "SIMULADO";
    }

    @Override
    public String urlDePago(PagoSolicitud pago) {
        return "/portal/pasarela-simulada/" + pago.getReferencia();
    }
}
