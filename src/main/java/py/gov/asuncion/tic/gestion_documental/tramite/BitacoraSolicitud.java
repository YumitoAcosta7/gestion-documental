package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.stereotype.Component;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.service.AuditoriaService;

// 📜 Registra los eventos de una solicitud (eventos_solicitud, inmutable). Cada cambio de estado deja uno.
@Component
public class BitacoraSolicitud {

    private final EventoSolicitudRepository repositorio;
    private final AvisosService avisos;

    public BitacoraSolicitud(EventoSolicitudRepository repositorio, AvisosService avisos) {
        this.repositorio = repositorio;
        this.avisos = avisos;
    }

    public void ciudadano(SolicitudTramite s, String tipo, EstadoSolicitud anterior, String detalle) {
        Ciudadano c = s.getCiudadano();
        guardar(s, tipo, anterior, detalle, true, EventoSolicitud.CIUDADANO,
                c.getNombreCompleto() + " (C.I. " + c.getDocumentoIdentidad() + ")", null);
    }

    // Lo que hace la Municipalidad y el contribuyente puede ver, se le avisa (AvisosService)
    public void funcionario(SolicitudTramite s, String tipo, EstadoSolicitud anterior, String detalle, boolean visible,
                            Usuario usuario, String dependencia) {
        guardar(s, tipo, anterior, detalle, visible, EventoSolicitud.FUNCIONARIO,
                usuario.getNombreCompleto() + " (" + usuario.getUsername() + ")", dependencia);
        if (visible) {
            avisos.avisar(s, tipo, detalle);
        }
    }

    public void sistema(SolicitudTramite s, String tipo, EstadoSolicitud anterior, String detalle, boolean visible) {
        guardar(s, tipo, anterior, detalle, visible, EventoSolicitud.SISTEMA, "Sistema", null);
        if (visible) {
            avisos.avisar(s, tipo, detalle);
        }
    }

    private void guardar(SolicitudTramite s, String tipo, EstadoSolicitud anterior, String detalle, boolean visible,
                         String actorTipo, String actor, String dependencia) {
        EventoSolicitud e = new EventoSolicitud();
        e.setSolicitudId(s.getId());
        e.setTipoEvento(tipo);
        e.setEstadoAnterior(anterior != null ? anterior.name() : null);
        e.setEstadoNuevo(s.getEstado() != null ? s.getEstado().name() : null);
        e.setDetalle(detalle);
        e.setVisibleCiudadano(visible);
        e.setActorTipo(actorTipo);
        e.setActor(recortar(actor, 200));
        e.setDependencia(recortar(dependencia, 200));
        e.setDireccionIp(recortar(AuditoriaService.ipDeLaPeticion(), 45));
        repositorio.save(e);
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }
}
