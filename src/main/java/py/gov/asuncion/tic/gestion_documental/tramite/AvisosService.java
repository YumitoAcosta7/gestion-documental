package py.gov.asuncion.tic.gestion_documental.tramite;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 🔔 Avisos al contribuyente sobre su trámite (V32). Cada evento visible que hace la Municipalidad (admisión,
// observación, avance, resultado...) deja un aviso en el portal y, si la persona dejó un correo, se le envía.
// Envío del correo (app.avisos.correo): "ninguno" (solo portal), "simulado" (demostración: se marca como
// enviado sin enviar) o "smtp" (con spring.mail.*). Los envíos se reintentan hasta 3 veces.
@Service
public class AvisosService {

    private static final Logger log = LoggerFactory.getLogger(AvisosService.class);
    static final int INTENTOS_MAXIMOS = 3;

    // Asunto del aviso según el evento de la bitácora; los que no están aquí no avisan
    static final Map<String, String> ASUNTOS = Map.ofEntries(
            Map.entry("PRESENTACION_VENTANILLA", "Recibimos su solicitud"),
            Map.entry("PAGO", "Pago acreditado"),
            Map.entry("ADMISION", "Su solicitud fue admitida"),
            Map.entry("OBSERVACION", "Su trámite tiene una observación"),
            Map.entry("AVANCE", "Su trámite avanzó"),
            Map.entry("RECHAZO", "Su solicitud no fue admitida"),
            Map.entry("FINALIZACION", "Su trámite finalizó"),
            Map.entry("DESISTIMIENTO", "Su solicitud fue archivada"));

    private final AvisoCiudadanoRepository avisos;
    private final ConfiguracionPortal configuracion;
    private final ObjectProvider<JavaMailSender> correo;
    private final String modo;
    private final String remitente;

    public AvisosService(AvisoCiudadanoRepository avisos, ConfiguracionPortal configuracion, ObjectProvider<JavaMailSender> correo,
                         @Value("${app.avisos.correo:ninguno}") String modo,
                         @Value("${app.avisos.remitente:no-responder@asuncion.gov.py}") String remitente) {
        this.avisos = avisos;
        this.configuracion = configuracion;
        this.correo = correo;
        this.modo = modo.trim().toLowerCase(Locale.ROOT);
        this.remitente = remitente;
    }

    // Lo llama la bitácora en la misma transacción del evento
    public void avisar(SolicitudTramite s, String tipoEvento, String detalle) {
        String asunto = ASUNTOS.get(tipoEvento);
        if (asunto == null || s.getCiudadano() == null) {
            return;
        }
        Ciudadano c = s.getCiudadano();
        AvisoCiudadano a = new AvisoCiudadano();
        a.setCiudadanoId(c.getId());
        a.setSolicitudId(s.getId());
        a.setAsunto(asunto + " · " + s.getNumero());
        a.setCuerpo(cuerpo(s, detalle));
        a.setCorreoDestino(c.getCorreo());
        a.setCorreoEstado(c.getCorreo() == null || c.getCorreo().isBlank() ? AvisoCiudadano.SIN_CORREO : AvisoCiudadano.PENDIENTE);
        avisos.save(a);
    }

    String cuerpo(SolicitudTramite s, String detalle) {
        return "Trámite: " + s.getTipoTramite().getNombre() + "\n"
                + "Solicitud: " + s.getNumero() + (s.getNumeroExpediente() != null ? " · Expediente " + s.getNumeroExpediente() : "") + "\n\n"
                + detalle + "\n\n"
                + "Siga su trámite en " + configuracion.getUrlPublica() + "/portal/solicitudes/" + s.getNumero() + "\n\n"
                + "Municipalidad de Asunción. Este mensaje es automático: no lo responda.";
    }

    // Envío de los correos pendientes, cada minuto
    @Scheduled(fixedDelayString = "${app.avisos.cada-ms:60000}", initialDelay = 30000)
    @Transactional
    public void enviarPendientes() {
        if ("ninguno".equals(modo)) {
            return;
        }
        List<AvisoCiudadano> pendientes = avisos.findByCorreoEstadoOrderByIdAsc(AvisoCiudadano.PENDIENTE, PageRequest.of(0, 50));
        for (AvisoCiudadano a : pendientes) {
            a.setCorreoIntentos(a.getCorreoIntentos() + 1);
            a.setCorreoFecha(LocalDateTime.now());
            if ("simulado".equals(modo)) {
                a.setCorreoEstado(AvisoCiudadano.SIMULADO);
                continue;
            }
            JavaMailSender emisor = correo.getIfAvailable();
            if (emisor == null) {
                a.setCorreoError("No hay servidor de correo configurado (spring.mail.host)");
                a.setCorreoEstado(a.getCorreoIntentos() >= INTENTOS_MAXIMOS ? AvisoCiudadano.FALLIDO : AvisoCiudadano.PENDIENTE);
                continue;
            }
            try {
                SimpleMailMessage m = new SimpleMailMessage();
                m.setFrom(remitente);
                m.setTo(a.getCorreoDestino());
                m.setSubject(a.getAsunto());
                m.setText(a.getCuerpo());
                emisor.send(m);
                a.setCorreoEstado(AvisoCiudadano.ENVIADO);
                a.setCorreoError(null);
            } catch (RuntimeException e) {
                String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                a.setCorreoError(error.length() > 300 ? error.substring(0, 300) : error);
                a.setCorreoEstado(a.getCorreoIntentos() >= INTENTOS_MAXIMOS ? AvisoCiudadano.FALLIDO : AvisoCiudadano.PENDIENTE);
                log.warn("No se pudo enviar el aviso {}: {}", a.getId(), a.getCorreoError());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<AvisoCiudadano> delCiudadano(Long ciudadanoId) {
        return avisos.findByCiudadanoIdOrderByFechaCreacionDescIdDesc(ciudadanoId, PageRequest.of(0, 100));
    }

    @Transactional(readOnly = true)
    public long sinLeer(Long ciudadanoId) {
        return ciudadanoId == null ? 0 : avisos.countByCiudadanoIdAndLeidoFalse(ciudadanoId);
    }

    @Transactional
    public void marcarLeidos(Long ciudadanoId) {
        avisos.marcarLeidos(ciudadanoId);
    }
}
