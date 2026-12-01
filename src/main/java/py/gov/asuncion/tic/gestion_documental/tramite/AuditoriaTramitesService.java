package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaDocumento;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaSistema;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.AuditoriaSistemaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.AuditoriaService;
import py.gov.asuncion.tic.gestion_documental.service.PoliticaAcceso;
import py.gov.asuncion.tic.gestion_documental.service.ReporteCsv;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

// 🛡️ Auditoría (rol AUDITOR, permiso VER_DECISIONES): qué hizo cada usuario, qué pasó con cada trámite, quién
// entró al sistema y quién cambió la configuración. Solo lectura. Lo que se audita se limita al ámbito del auditor,
// y cada consulta de la actividad de una persona y cada exportación quedan en la auditoría del sistema.
@Service
public class AuditoriaTramitesService {

    static final List<String> ROLES_AUDITORIA = List.of("AUDITOR");
    static final int LIMITE = 500;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public record Actividad(LocalDateTime fecha, String origen, String accion, String detalle, String referencia, String ip) {}

    public record FilaEvento(LocalDateTime fecha, Long solicitudId, String numero, String expediente, String tramite, String tipoEvento,
                             String actorTipo, String actor, String dependencia, String detalle, String ip) {}

    public record Bitacora(SolicitudTramite solicitud, List<EventoSolicitud> eventos, List<InformeTramite> informes,
                           List<ConsultaTramite> consultas, Map<Integer, String> usuarios) {}

    private final AuditoriaConsultasRepository consultas;
    private final SolicitudTramiteRepository solicitudes;
    private final EventoSolicitudRepository eventos;
    private final InformeTramiteRepository informes;
    private final ConsultaTramiteRepository consultasTramite;
    private final PasoTramiteRepository pasos;
    private final InicioSesionRepository inicios;
    private final UsuarioRepository usuarios;
    private final DependenciaRepository dependencias;
    private final PoliticaAcceso politica;
    private final AuditoriaSistemaRepository auditoria;

    public AuditoriaTramitesService(AuditoriaConsultasRepository consultas, SolicitudTramiteRepository solicitudes,
                                    EventoSolicitudRepository eventos, InformeTramiteRepository informes,
                                    ConsultaTramiteRepository consultasTramite, PasoTramiteRepository pasos,
                                    InicioSesionRepository inicios, UsuarioRepository usuarios, DependenciaRepository dependencias,
                                    PoliticaAcceso politica, AuditoriaSistemaRepository auditoria) {
        this.consultas = consultas;
        this.solicitudes = solicitudes;
        this.eventos = eventos;
        this.informes = informes;
        this.consultasTramite = consultasTramite;
        this.pasos = pasos;
        this.inicios = inicios;
        this.usuarios = usuarios;
        this.dependencias = dependencias;
        this.politica = politica;
        this.auditoria = auditoria;
    }

    // ── Usuarios ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Usuario> usuariosAuditables(Usuario auditor) {
        Set<Integer> deps = new HashSet<>(ambito(auditor));
        return usuarios.findAll().stream()
                .filter(u -> u.getDependencia() != null && deps.contains(u.getDependencia().getId()))
                .sorted(Comparator.comparing(Usuario::getNombreCompleto, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    // Todo lo que hizo una persona en el período, de las cuatro bitácoras, lo más reciente primero
    @Transactional
    public List<Actividad> actividad(Usuario auditor, Integer usuarioId, LocalDate desde, LocalDate hasta) {
        Usuario u = usuarios.findById(usuarioId).orElseThrow(() -> new NoSuchElementException("Usuario inexistente"));
        if (u.getDependencia() == null || !ambito(auditor).contains(u.getDependencia().getId())) {
            throw new AccessDeniedException("Ese usuario no pertenece a su ámbito de auditoría.");
        }
        LocalDateTime d = desde.atStartOfDay();
        LocalDateTime h = hasta.plusDays(1).atStartOfDay();
        PageRequest pagina = PageRequest.of(0, LIMITE);
        List<Actividad> lista = new ArrayList<>();
        inicios.findByUsuarioIdAndFechaHoraBetweenOrderByFechaHoraDesc(u.getId(), d, h).forEach(i ->
                lista.add(new Actividad(i.getFechaHora(), "Inicio de sesión", i.getExito() ? "Entró al sistema" : "Intento fallido",
                        i.getMotivo() == null ? "" : i.getMotivo(), "", i.getDireccionIp())));
        for (Object[] fila : consultas.eventosDeFuncionario("%(" + u.getUsername() + ")", d, h, pagina)) {
            EventoSolicitud e = (EventoSolicitud) fila[0];
            SolicitudTramite s = (SolicitudTramite) fila[1];
            lista.add(new Actividad(e.getFechaHora(), "Trámites", e.getTipoEvento(), e.getDetalle(),
                    s.getNumero() + (s.getNumeroExpediente() != null ? " · " + s.getNumeroExpediente() : ""), e.getDireccionIp()));
        }
        for (AuditoriaDocumento a : consultas.expedientesDeUsuario(u.getUsername(), d, h, pagina)) {
            lista.add(new Actividad(a.getFechaHora(), "Expedientes", a.getTipoEvento(), a.getDescripcionDetalle(),
                    a.getDocumento().getCodigoCuti(), a.getDireccionIp()));
        }
        for (AuditoriaSistema a : consultas.sistemaDeUsuario(u.getId(), d, h, pagina)) {
            lista.add(new Actividad(a.getFechaHora(), "Administración y configuración", a.getAccion(), a.getDetalle(),
                    a.getEntidad() + (a.getEntidadId() != null ? " " + a.getEntidadId() : ""), ""));
        }
        lista.sort(Comparator.comparing(Actividad::fecha).reversed());
        registrar(auditor, "CONSULTA_ACTIVIDAD_USUARIO", "Actividad de " + u.getUsername() + " del " + desde + " al " + hasta
                + ": " + lista.size() + " registros");
        return lista.size() > LIMITE ? lista.subList(0, LIMITE) : lista;
    }

    // ── Trámites ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<FilaEvento> eventos(Usuario auditor, LocalDate desde, LocalDate hasta, String tipo, String texto) {
        List<Integer> deps = ambito(auditor);
        if (deps.isEmpty()) {
            return List.of();
        }
        String filtroTexto = texto == null || texto.isBlank() ? "" : "%" + texto.strip().toLowerCase(Locale.ROOT) + "%";
        List<FilaEvento> filas = new ArrayList<>();
        for (Object[] fila : consultas.eventosTramites(deps, desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(),
                tipo == null ? "" : tipo, filtroTexto, PageRequest.of(0, LIMITE))) {
            EventoSolicitud e = (EventoSolicitud) fila[0];
            SolicitudTramite s = (SolicitudTramite) fila[1];
            filas.add(new FilaEvento(e.getFechaHora(), s.getId(), s.getNumero(), s.getNumeroExpediente(), s.getTipoTramite().getNombre(),
                    e.getTipoEvento(), e.getActorTipo(),
                    // El contribuyente no se identifica en la auditoría general: está en el detalle de la solicitud
                    EventoSolicitud.CIUDADANO.equals(e.getActorTipo()) ? "Contribuyente" : e.getActor(),
                    e.getDependencia(), e.getDetalle(), e.getDireccionIp()));
        }
        return filas;
    }

    @Transactional(readOnly = true)
    public List<String> tiposDeEvento() {
        return consultas.tiposDeEvento();
    }

    @Transactional
    public byte[] exportarEventos(Usuario auditor, LocalDate desde, LocalDate hasta, String tipo, String texto) {
        List<FilaEvento> filas = eventos(auditor, desde, hasta, tipo, texto);
        registrar(auditor, "EXPORTACION_AUDITORIA_TRAMITES", "Período " + desde + " a " + hasta
                + (tipo != null && !tipo.isBlank() ? ", evento " + tipo : "") + (texto != null && !texto.isBlank() ? ", texto «" + texto + "»" : "")
                + ": " + filas.size() + " filas");
        List<List<String>> tabla = new ArrayList<>();
        tabla.add(List.of("Fecha", "Solicitud", "Expediente", "Trámite", "Evento", "Quién", "Dependencia", "Detalle", "IP"));
        filas.forEach(f -> tabla.add(List.of(f.fecha().format(FECHA), f.numero(), f.expediente() == null ? "" : f.expediente(), f.tramite(),
                f.tipoEvento(), f.actor(), f.dependencia() == null ? "" : f.dependencia(), f.detalle(), f.ip() == null ? "" : f.ip())));
        String cuerpo = tabla.stream().map(fila -> fila.stream().map(ReporteCsv::celda).collect(Collectors.joining(";")))
                .collect(Collectors.joining("\r\n", "﻿", "\r\n"));
        return cuerpo.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    // La bitácora completa de una solicitud, de solo lectura
    @Transactional(readOnly = true)
    public Bitacora bitacora(Usuario auditor, Long solicitudId) {
        SolicitudTramite s = solicitudes.findById(solicitudId).orElseThrow(() -> new NoSuchElementException("Solicitud inexistente"));
        List<Integer> deps = ambito(auditor);
        boolean ve = deps.contains(s.getTipoTramite().getDependenciaRecepcionId())
                || pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()).stream().anyMatch(p -> deps.contains(p.getDependenciaId()));
        if (!ve) {
            throw new AccessDeniedException("Esta solicitud no pertenece a su ámbito de auditoría.");
        }
        List<InformeTramite> listaInformes = informes.findBySolicitudIdOrderByFechaCargaAscIdAsc(s.getId());
        List<ConsultaTramite> listaConsultas = consultasTramite.findBySolicitudIdOrderByFechaSolicitudAscIdAsc(s.getId());
        Set<Integer> ids = new HashSet<>();
        listaInformes.forEach(i -> {
            ids.add(i.getCargadoPorId());
            if (i.getRevisadoPorId() != null) {
                ids.add(i.getRevisadoPorId());
            }
        });
        listaConsultas.forEach(c -> {
            ids.add(c.getSolicitadaPorId());
            if (c.getRespondidaPorId() != null) {
                ids.add(c.getRespondidaPorId());
            }
        });
        Map<Integer, String> nombres = usuarios.findAllById(ids).stream()
                .collect(Collectors.toMap(Usuario::getId, u -> u.getNombreCompleto() + " (" + u.getUsername() + ")"));
        return new Bitacora(s, eventos.findBySolicitudIdOrderByFechaHoraAscIdAsc(s.getId()), listaInformes, listaConsultas, nombres);
    }

    // ── Inicios de sesión ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<InicioSesion> inicios(Usuario auditor, LocalDate desde, LocalDate hasta, String cuenta, Boolean exito) {
        Set<Integer> idsUsuarios = usuariosAuditables(auditor).stream().map(Usuario::getId).collect(Collectors.toSet());
        boolean todaLaInstitucion = abarcaTodaLaInstitucion(auditor);
        return inicios.buscar(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(), cuenta == null ? "" : cuenta.strip(), exito,
                        PageRequest.of(0, LIMITE)).stream()
                // Del portal y los intentos con cuentas que no existen, solo quien audita toda la institución
                .filter(i -> (i.getUsuarioId() != null && idsUsuarios.contains(i.getUsuarioId())) || todaLaInstitucion)
                .toList();
    }

    // ── Configuración ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AuditoriaSistema> cambiosDeConfiguracion(Usuario auditor, LocalDate desde, LocalDate hasta) {
        exigir(auditor);
        List<AuditoriaSistema> lista = consultas.cambiosDeConfiguracion(desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(), PageRequest.of(0, LIMITE));
        lista.forEach(a -> a.getUsuario().getNombreCompleto());
        return lista;
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private List<Integer> ambito(Usuario auditor) {
        exigir(auditor);
        return solicitudes.dependenciasConRol(auditor.getId(), ROLES_AUDITORIA);
    }

    private boolean abarcaTodaLaInstitucion(Usuario auditor) {
        List<Integer> deps = ambito(auditor);
        return dependencias.findAllById(deps).stream().anyMatch(d -> d.getDependenciaPadreId() == null);
    }

    private void exigir(Usuario auditor) {
        politica.exigir(auditor, Accion.VER_DECISIONES, "Solo el rol de auditoría accede a esta sección.");
    }

    private void registrar(Usuario auditor, String accion, String detalle) {
        auditoria.marcarIp(AuditoriaService.ipDeLaPeticion());
        auditoria.save(AuditoriaSistema.builder().usuario(auditor).accion(accion).entidad("AUDITORIA").detalle(detalle).build());
    }
}
