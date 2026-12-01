package py.gov.asuncion.tic.gestion_documental.tramite;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

// ⚙️ Opciones del portal del contribuyente (docs/diseno-piloto-portal-tramites.md §3)
@Component
public class ConfiguracionPortal {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracionPortal.class);

    public enum Identidad { NINGUNA, SIMULADA, MITIC }

    private final Identidad identidad;
    private final String urlPublica;
    private final int maxSolicitudesDia;
    private final boolean pagoHabilitado;

    public ConfiguracionPortal(@Value("${app.portal.identidad:ninguna}") String identidad,
                               @Value("${app.portal.url-publica:http://localhost:8080}") String urlPublica,
                               @Value("${app.portal.max-solicitudes-dia:5}") int maxSolicitudesDia,
                               @Value("${app.portal.pago:ninguno}") String pago) {
        this.identidad = Identidad.valueOf(identidad.trim().toUpperCase(Locale.ROOT));
        this.urlPublica = urlPublica.endsWith("/") ? urlPublica.substring(0, urlPublica.length() - 1) : urlPublica;
        this.maxSolicitudesDia = maxSolicitudesDia;
        this.pagoHabilitado = !"ninguno".equalsIgnoreCase(pago.trim());
        if (this.identidad == Identidad.SIMULADA) {
            log.warn("IDENTIDAD SIMULADA ACTIVA (app.portal.identidad=simulada): cualquiera entra al portal con cualquier cédula. No usar en producción");
        }
        if (this.identidad == Identidad.MITIC) {
            // Falta la documentación técnica de la integración: no se arranca con una opción que no funciona
            throw new IllegalStateException("app.portal.identidad=mitic todavía no está implementada: falta la documentación de la integración con el MITIC");
        }
    }

    public Identidad getIdentidad() {
        return identidad;
    }

    public boolean isIdentidadSimulada() {
        return identidad == Identidad.SIMULADA;
    }

    public boolean isIngresoHabilitado() {
        return identidad != Identidad.NINGUNA;
    }

    public String getUrlPublica() {
        return urlPublica;
    }

    public String urlVerificacion(String codigo) {
        return urlPublica + "/verificar/" + codigo;
    }

    public int getMaxSolicitudesDia() {
        return maxSolicitudesDia;
    }

    public boolean isPagoHabilitado() {
        return pagoHabilitado;
    }
}
