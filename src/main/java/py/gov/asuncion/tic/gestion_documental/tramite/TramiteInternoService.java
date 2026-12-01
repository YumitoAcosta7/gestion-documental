package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import py.gov.asuncion.tic.gestion_documental.domain.Dependencia;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.DocumentoRepository;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.CanalService;
import py.gov.asuncion.tic.gestion_documental.service.Organigrama;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

// 🏛️ Lo que hacen los funcionarios con las solicitudes del portal (docs/diseno-piloto-portal-tramites.md §2 y §4):
// la mesa virtual admite, observa o rechaza; en cada paso un técnico carga el informe y un RESPONSABLE de la
// oficina, que no puede ser quien lo cargó, lo aprueba o lo devuelve. Al aprobar el último paso se emite el
// documento con su código de verificación.
@Service
public class TramiteInternoService {

    // Roles que trabajan los trámites de una dependencia y rol que aprueba
    static final List<String> ROLES_TRAMITE = List.of("MESA_ENTRADA", "RESPONSABLE", "OPERADOR");
    static final List<String> ROLES_APROBACION = List.of("RESPONSABLE");

    public enum Bandeja {
        POR_ADMITIR("Por admitir", EnumSet.of(EstadoSolicitud.PRESENTADA)),
        EN_TRAMITE("En trámite", EnumSet.of(EstadoSolicitud.EN_TRAMITE)),
        OBSERVADAS("Esperando al contribuyente", EnumSet.of(EstadoSolicitud.OBSERVADA)),
        CERRADAS("Cerradas (90 días)", EnumSet.of(EstadoSolicitud.FINALIZADA, EstadoSolicitud.RECHAZADA, EstadoSolicitud.DESISTIDA));

        private final String titulo;
        private final Set<EstadoSolicitud> estados;

        Bandeja(String titulo, Set<EstadoSolicitud> estados) {
            this.titulo = titulo;
            this.estados = estados;
        }

        public String getTitulo() {
            return titulo;
        }
    }

    public record Fila(SolicitudTramite solicitud, String paso, String oficina) {}

    public record Acciones(boolean admitir, boolean observar, boolean rechazar, boolean cargarInforme,
                           boolean aprobar, boolean devolverInforme, boolean retroceder, boolean archivarSinRespuesta,
                           boolean consultar) {}

    public record Detalle(SolicitudTramite solicitud, List<DatoSolicitud> datos, List<AdjuntoSolicitud> adjuntos,
                          Map<Integer, String> requisitos, List<PasoTramite> pasos, List<InformeTramite> informes,
                          List<EventoSolicitud> eventos, List<PagoSolicitud> pagos, Optional<DocumentoEmitido> emitido,
                          Map<Integer, String> dependencias, Map<Integer, String> usuarios, Acciones acciones,
                          Optional<InformeTramite> propuesto, List<ConsultaTramite> consultas, Set<Long> consultasPorResponder) {

        public boolean hayConsultaPendiente() {
            return consultas.stream().anyMatch(c -> ConsultaTramite.PENDIENTE.equals(c.getEstado()));
        }
    }

    // Consultas recibidas por las oficinas del usuario, pendientes de respuesta
    public record FilaConsulta(ConsultaTramite consulta, SolicitudTramite solicitud, String origen) {}

    private final SolicitudTramiteRepository solicitudes;
    private final PasoTramiteRepository pasos;
    private final RequisitoTramiteRepository requisitos;
    private final DatoSolicitudRepository datos;
    private final AdjuntoSolicitudRepository adjuntos;
    private final InformeTramiteRepository informes;
    private final EventoSolicitudRepository eventos;
    private final PagoSolicitudRepository pagos;
    private final DocumentoEmitidoRepository emitidos;
    private final DependenciaRepository dependencias;
    private final UsuarioRepository usuarios;
    private final DocumentoRepository documentoRepository;
    private final CanalService canalService;
    private final AlmacenTramites almacen;
    private final BitacoraSolicitud bitacora;
    private final PlazosHabiles plazos;
    private final ConfiguracionPortal configuracion;
    private ConsultaTramiteRepository consultas;

    @org.springframework.beans.factory.annotation.Autowired
    void setConsultas(ConsultaTramiteRepository consultas) {
        this.consultas = consultas;
    }

    public TramiteInternoService(SolicitudTramiteRepository solicitudes, PasoTramiteRepository pasos,
                                 RequisitoTramiteRepository requisitos, DatoSolicitudRepository datos,
                                 AdjuntoSolicitudRepository adjuntos, InformeTramiteRepository informes,
                                 EventoSolicitudRepository eventos, PagoSolicitudRepository pagos,
                                 DocumentoEmitidoRepository emitidos, DependenciaRepository dependencias,
                                 UsuarioRepository usuarios, DocumentoRepository documentoRepository, CanalService canalService,
                                 AlmacenTramites almacen, BitacoraSolicitud bitacora, PlazosHabiles plazos,
                                 ConfiguracionPortal configuracion) {
        this.solicitudes = solicitudes;
        this.pasos = pasos;
        this.requisitos = requisitos;
        this.datos = datos;
        this.adjuntos = adjuntos;
        this.informes = informes;
        this.eventos = eventos;
        this.pagos = pagos;
        this.emitidos = emitidos;
        this.dependencias = dependencias;
        this.usuarios = usuarios;
        this.documentoRepository = documentoRepository;
        this.canalService = canalService;
        this.almacen = almacen;
        this.bitacora = bitacora;
        this.plazos = plazos;
        this.configuracion = configuracion;
    }

    // ── Bandeja ─────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Fila> bandeja(Usuario usuario, Bandeja bandeja) {
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        if (deps.isEmpty()) {
            return List.of();
        }
        List<SolicitudTramite> lista = bandeja == Bandeja.CERRADAS
                ? solicitudes.cerradas(deps, bandeja.estados, LocalDateTime.now().minusDays(90))
                : solicitudes.bandeja(deps, bandeja.estados);
        Map<Integer, String> nombres = nombresDependencias(lista.stream().map(s -> s.getTipoTramite().getDependenciaRecepcionId()).toList());
        List<Fila> filas = new ArrayList<>();
        for (SolicitudTramite s : lista) {
            if (s.getPasoActual() == null) {
                filas.add(new Fila(s, "Verificación de requisitos", nombres.get(s.getTipoTramite().getDependenciaRecepcionId())));
            } else {
                PasoTramite p = pasos.findByTipoTramiteIdAndOrden(s.getTipoTramite().getId(), s.getPasoActual()).orElse(null);
                filas.add(new Fila(s, p != null ? p.getOrden() + ". " + p.getNombre() : "-",
                        p != null ? nombreDependencia(p.getDependenciaId()) : "-"));
            }
        }
        return filas;
    }

    @Transactional(readOnly = true)
    public Map<Bandeja, Integer> contadores(Usuario usuario) {
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        Map<Bandeja, Integer> mapa = new EnumMap<>(Bandeja.class);
        for (Bandeja b : Bandeja.values()) {
            if (b != Bandeja.CERRADAS) {
                mapa.put(b, deps.isEmpty() ? 0 : solicitudes.bandeja(deps, b.estados).size());
            }
        }
        return mapa;
    }

    // ── Detalle ─────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Detalle detalle(Usuario usuario, Long id) {
        SolicitudTramite s = accesible(usuario, id);
        List<PasoTramite> listaPasos = pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId());
        List<InformeTramite> listaInformes = informes.findBySolicitudIdOrderByFechaCargaAscIdAsc(s.getId());
        Optional<InformeTramite> propuesto = listaInformes.stream().filter(i -> InformeTramite.PROPUESTO.equals(i.getEstado())).findFirst();

        List<ConsultaTramite> listaConsultas = consultas.findBySolicitudIdOrderByFechaSolicitudAscIdAsc(s.getId());
        Set<Integer> idsDeps = new HashSet<>();
        idsDeps.add(s.getTipoTramite().getDependenciaRecepcionId());
        listaPasos.forEach(p -> idsDeps.add(p.getDependenciaId()));
        Set<Integer> idsUsuarios = new HashSet<>();
        listaInformes.forEach(i -> {
            idsUsuarios.add(i.getCargadoPorId());
            if (i.getRevisadoPorId() != null) {
                idsUsuarios.add(i.getRevisadoPorId());
            }
        });
        listaConsultas.forEach(c -> {
            idsDeps.add(c.getDependenciaOrigenId());
            idsDeps.add(c.getDependenciaDestinoId());
            idsUsuarios.add(c.getSolicitadaPorId());
            if (c.getRespondidaPorId() != null) {
                idsUsuarios.add(c.getRespondidaPorId());
            }
        });
        Map<Integer, String> nombresUsuarios = usuarios.findAllById(idsUsuarios).stream()
                .collect(Collectors.toMap(Usuario::getId, Usuario::getNombreCompleto));
        Map<Integer, String> nombresRequisitos = requisitos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()).stream()
                .collect(Collectors.toMap(RequisitoTramite::getId, RequisitoTramite::getDescripcion));
        List<Integer> trabaja = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        Set<Long> porResponder = listaConsultas.stream()
                .filter(c -> ConsultaTramite.PENDIENTE.equals(c.getEstado()) && trabaja.contains(c.getDependenciaDestinoId()))
                .map(ConsultaTramite::getId).collect(Collectors.toSet());

        return new Detalle(s, datos.findBySolicitudIdOrderByIdAsc(s.getId()), adjuntos.findBySolicitudIdOrderByFechaSubidaAscIdAsc(s.getId()),
                nombresRequisitos, listaPasos, listaInformes, eventos.findBySolicitudIdOrderByFechaHoraAscIdAsc(s.getId()),
                pagos.findBySolicitudIdOrderByFechaCreacionAsc(s.getId()), emitidos.findFirstBySolicitudIdOrderByFechaEmisionDesc(s.getId()),
                nombresDependencias(idsDeps), nombresUsuarios, acciones(usuario, s, propuesto), propuesto, listaConsultas, porResponder);
    }

    // ── Consultas a otra oficina (desvío con retorno) ─────────────────────────────

    @Transactional(readOnly = true)
    public List<FilaConsulta> consultasRecibidas(Usuario usuario) {
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        if (deps.isEmpty()) {
            return List.of();
        }
        List<ConsultaTramite> lista = consultas.findByDependenciaDestinoIdInAndEstadoOrderByFechaSolicitudAsc(deps, ConsultaTramite.PENDIENTE);
        Map<Integer, String> nombres = nombresDependencias(lista.stream().map(ConsultaTramite::getDependenciaOrigenId).toList());
        return lista.stream().map(c -> new FilaConsulta(c, solicitudes.findById(c.getSolicitudId()).orElseThrow(),
                nombres.get(c.getDependenciaOrigenId()))).toList();
    }

    @Transactional(readOnly = true)
    public long contarConsultasRecibidas(Usuario usuario) {
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        return deps.isEmpty() ? 0 : consultas.countByDependenciaDestinoIdInAndEstado(deps, ConsultaTramite.PENDIENTE);
    }

    @Transactional
    public void consultar(Usuario usuario, Long id, Integer destinoId, String pregunta) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.EN_TRAMITE, "consultar a otra oficina");
        Integer dep = dependenciaDelPaso(s);
        exigirRol(usuario, dep, ROLES_TRAMITE, "Solo la oficina del paso en curso hace consultas.");
        if (destinoId == null || dependencias.findById(destinoId).isEmpty()) {
            throw new IllegalArgumentException("Elija la oficina a la que consulta.");
        }
        if (destinoId.equals(dep)) {
            throw new IllegalArgumentException("La consulta va a otra oficina, no a la propia.");
        }
        String texto = motivoValido(pregunta, "la consulta");
        ConsultaTramite c = new ConsultaTramite();
        c.setSolicitudId(s.getId());
        c.setPasoOrden(s.getPasoActual());
        c.setDependenciaOrigenId(dep);
        c.setDependenciaDestinoId(destinoId);
        c.setPregunta(texto);
        c.setSolicitadaPorId(usuario.getId());
        consultas.save(c);
        bitacora.funcionario(s, "CONSULTA", s.getEstado(), "Consulta a " + nombreDependencia(destinoId) + ": " + texto,
                false, usuario, nombreDependencia(dep));
    }

    @Transactional
    public void responderConsulta(Usuario usuario, Long id, Long consultaId, String respuesta, MultipartFile pdf) {
        SolicitudTramite s = accesible(usuario, id);
        ConsultaTramite c = consultas.findByIdAndSolicitudId(consultaId, s.getId())
                .orElseThrow(() -> new NoSuchElementException("Consulta inexistente"));
        if (!ConsultaTramite.PENDIENTE.equals(c.getEstado())) {
            throw new IllegalStateException("La consulta ya fue respondida o retirada.");
        }
        exigirRol(usuario, c.getDependenciaDestinoId(), ROLES_TRAMITE, "Responde la oficina consultada.");
        String texto = motivoValido(respuesta, "la respuesta");
        if (pdf != null && !pdf.isEmpty()) {
            AlmacenTramites.Guardado g = almacen.guardarPdf(pdf, "CONS_" + s.getNumeroExpediente());
            c.setNombreOriginal(pdf.getOriginalFilename() == null ? "respuesta.pdf" : pdf.getOriginalFilename());
            c.setRutaAlmacenamiento(g.nombre());
            c.setSha256(g.sha256());
        }
        c.setEstado(ConsultaTramite.RESPONDIDA);
        c.setRespuesta(texto);
        c.setRespondidaPorId(usuario.getId());
        c.setFechaRespuesta(LocalDateTime.now());
        bitacora.funcionario(s, "CONSULTA_RESPONDIDA", s.getEstado(), "Respuesta de " + nombreDependencia(c.getDependenciaDestinoId())
                + ": " + texto, false, usuario, nombreDependencia(c.getDependenciaDestinoId()));
    }

    @Transactional
    public void retirarConsulta(Usuario usuario, Long id, Long consultaId) {
        SolicitudTramite s = accesible(usuario, id);
        ConsultaTramite c = consultas.findByIdAndSolicitudId(consultaId, s.getId())
                .orElseThrow(() -> new NoSuchElementException("Consulta inexistente"));
        if (!ConsultaTramite.PENDIENTE.equals(c.getEstado())) {
            throw new IllegalStateException("La consulta ya fue respondida o retirada.");
        }
        exigirRol(usuario, c.getDependenciaOrigenId(), ROLES_TRAMITE, "Retira la consulta la oficina que la hizo.");
        c.setEstado(ConsultaTramite.RETIRADA);
        bitacora.funcionario(s, "CONSULTA_RETIRADA", s.getEstado(), "Consulta a " + nombreDependencia(c.getDependenciaDestinoId())
                + " retirada", false, usuario, nombreDependencia(c.getDependenciaOrigenId()));
    }

    @Transactional(readOnly = true)
    public PortalService.Archivo respuestaConsulta(Usuario usuario, Long id, Long consultaId) {
        SolicitudTramite s = accesible(usuario, id);
        ConsultaTramite c = consultas.findByIdAndSolicitudId(consultaId, s.getId())
                .filter(x -> x.getRutaAlmacenamiento() != null).orElseThrow(() -> new NoSuchElementException("Sin documento"));
        return new PortalService.Archivo(c.getNombreOriginal(), almacen.leer(c.getRutaAlmacenamiento()));
    }

    private Acciones acciones(Usuario usuario, SolicitudTramite s, Optional<InformeTramite> propuesto) {
        List<Integer> trabaja = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        List<Integer> aprueba = solicitudes.dependenciasConRol(usuario.getId(), ROLES_APROBACION);
        boolean enMesa = s.getEstado() == EstadoSolicitud.PRESENTADA && trabaja.contains(s.getTipoTramite().getDependenciaRecepcionId());
        Integer depPaso = s.getEstado() == EstadoSolicitud.EN_TRAMITE ? dependenciaDelPaso(s) : null;
        boolean enPaso = depPaso != null && trabaja.contains(depPaso);
        boolean apruebaPaso = depPaso != null && aprueba.contains(depPaso);
        boolean hayPropuesto = propuesto.isPresent();
        boolean propioPropuesto = hayPropuesto && propuesto.get().getCargadoPorId().equals(usuario.getId());
        boolean observadaVencida = s.getEstado() == EstadoSolicitud.OBSERVADA && s.vencida()
                && trabaja.contains(dependenciaQueObservo(s));
        boolean consultaPendiente = consultas.existsBySolicitudIdAndEstado(s.getId(), ConsultaTramite.PENDIENTE);
        return new Acciones(enMesa, enMesa || (enPaso && !hayPropuesto), enMesa, enPaso && !hayPropuesto,
                apruebaPaso && hayPropuesto && !propioPropuesto && !consultaPendiente, apruebaPaso && hayPropuesto,
                apruebaPaso && !hayPropuesto && s.getPasoActual() != null && s.getPasoActual() > 1, observadaVencida, enPaso);
    }

    // ── Mesa virtual ────────────────────────────────────────────────────────────────

    @Transactional
    public SolicitudTramite admitir(Usuario usuario, Long id) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.PRESENTADA, "admitir");
        Integer recepcion = s.getTipoTramite().getDependenciaRecepcionId();
        exigirRol(usuario, recepcion, ROLES_TRAMITE, "Solo la mesa virtual del trámite admite la solicitud.");
        PasoTramite primero = pasos.findByTipoTramiteIdAndOrden(s.getTipoTramite().getId(), 1)
                .orElseThrow(() -> new IllegalStateException("El trámite no tiene pasos configurados. Avise a la Dirección de TIC."));
        EstadoSolicitud anterior = s.getEstado();
        s.setNumeroExpediente(numeroExpediente(recepcion));
        s.setEstado(EstadoSolicitud.EN_TRAMITE);
        s.setPasoActual(1);
        s.setFechaAdmision(LocalDateTime.now());
        s.setObservacion(null);
        s.setPlazoVence(plazos.vencimiento(LocalDate.now(), primero.getDiasHabiles()));
        bitacora.funcionario(s, "ADMISION", anterior, "Solicitud admitida. Expediente " + s.getNumeroExpediente()
                + ". Pasa a: " + primero.getNombre() + ".", true, usuario, nombreDependencia(recepcion));
        return s;
    }

    @Transactional
    public void observar(Usuario usuario, Long id, String motivo) {
        SolicitudTramite s = accesible(usuario, id);
        String texto = motivoValido(motivo, "la observación");
        if (s.getEstado() == EstadoSolicitud.PRESENTADA) {
            exigirRol(usuario, s.getTipoTramite().getDependenciaRecepcionId(), ROLES_TRAMITE, "Solo la mesa virtual observa la solicitud.");
        } else if (s.getEstado() == EstadoSolicitud.EN_TRAMITE) {
            exigirRol(usuario, dependenciaDelPaso(s), ROLES_TRAMITE, "Solo la oficina del paso en curso observa la solicitud.");
            if (informes.findBySolicitudIdAndEstado(s.getId(), InformeTramite.PROPUESTO).isPresent()) {
                throw new IllegalStateException("Hay un informe esperando aprobación: apruébelo o devuélvalo antes de observar.");
            }
        } else {
            throw new IllegalStateException("Solo se observa una solicitud presentada o en trámite.");
        }
        EstadoSolicitud anterior = s.getEstado();
        Integer dep = s.getEstado() == EstadoSolicitud.PRESENTADA ? s.getTipoTramite().getDependenciaRecepcionId() : dependenciaDelPaso(s);
        s.setEstado(EstadoSolicitud.OBSERVADA);
        s.setObservacion(texto);
        s.setPlazoVence(plazos.vencimiento(LocalDate.now(), s.getTipoTramite().getDiasObservacion()));
        bitacora.funcionario(s, "OBSERVACION", anterior, "Observación: " + texto + " Plazo para responder: "
                + s.getPlazoVence().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ".", true, usuario, nombreDependencia(dep));
    }

    @Transactional
    public void rechazar(Usuario usuario, Long id, String motivo) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.PRESENTADA, "rechazar");
        Integer recepcion = s.getTipoTramite().getDependenciaRecepcionId();
        exigirRol(usuario, recepcion, ROLES_TRAMITE, "Solo la mesa virtual rechaza la solicitud.");
        String texto = motivoValido(motivo, "el motivo del rechazo");
        EstadoSolicitud anterior = s.getEstado();
        s.setEstado(EstadoSolicitud.RECHAZADA);
        s.setObservacion(texto);
        s.setPlazoVence(null);
        s.setFechaFinalizacion(LocalDateTime.now());
        bitacora.funcionario(s, "RECHAZO", anterior, "Solicitud no admitida: " + texto, true, usuario, nombreDependencia(recepcion));
    }

    // Observada y sin respuesta en el plazo: se cierra como desistida
    @Transactional
    public void archivarSinRespuesta(Usuario usuario, Long id) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.OBSERVADA, "archivar por falta de respuesta");
        if (!s.vencida()) {
            throw new IllegalStateException("El contribuyente todavía está dentro del plazo para responder.");
        }
        Integer dep = dependenciaQueObservo(s);
        exigirRol(usuario, dep, ROLES_TRAMITE, "Solo la oficina que observó la solicitud la archiva.");
        EstadoSolicitud anterior = s.getEstado();
        s.setEstado(EstadoSolicitud.DESISTIDA);
        s.setObservacion("Sin respuesta a la observación dentro del plazo");
        s.setPlazoVence(null);
        s.setFechaFinalizacion(LocalDateTime.now());
        bitacora.funcionario(s, "DESISTIMIENTO", anterior, "Archivada por falta de respuesta a la observación dentro del plazo.",
                true, usuario, nombreDependencia(dep));
    }

    // ── Pasos ───────────────────────────────────────────────────────────────────────

    @Transactional
    public void cargarInforme(Usuario usuario, Long id, MultipartFile pdf, ResultadoTramite resultado, String resumen) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.EN_TRAMITE, "cargar el informe");
        Integer dep = dependenciaDelPaso(s);
        exigirRol(usuario, dep, ROLES_TRAMITE, "Solo la oficina del paso en curso carga el informe.");
        if (resultado == null) {
            throw new IllegalArgumentException("Indique el resultado que propone el informe.");
        }
        String texto = motivoValido(resumen, "el resumen del informe");
        if (informes.findBySolicitudIdAndEstado(s.getId(), InformeTramite.PROPUESTO).isPresent()) {
            throw new IllegalStateException("Ya hay un informe esperando aprobación.");
        }
        AlmacenTramites.Guardado g = almacen.guardarPdf(pdf, "INF_" + s.getNumeroExpediente());
        InformeTramite i = new InformeTramite();
        i.setSolicitudId(s.getId());
        i.setPasoOrden(s.getPasoActual());
        i.setResultadoPropuesto(resultado);
        i.setResumen(texto);
        i.setNombreOriginal(pdf.getOriginalFilename() == null ? "informe.pdf" : pdf.getOriginalFilename());
        i.setRutaAlmacenamiento(g.nombre());
        i.setSha256(g.sha256());
        i.setCargadoPorId(usuario.getId());
        // Dos cargas simultáneas: el índice único uq_informe_propuesto deja pasar una sola
        informes.save(i);
        bitacora.funcionario(s, "INFORME_CARGADO", s.getEstado(), "Informe del paso " + s.getPasoActual() + " cargado. Propone: "
                + resultado + ". " + texto, false, usuario, nombreDependencia(dep));
    }

    @Transactional
    public void devolverInforme(Usuario usuario, Long id, String motivo) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.EN_TRAMITE, "devolver el informe");
        Integer dep = dependenciaDelPaso(s);
        exigirRol(usuario, dep, ROLES_APROBACION, "Solo un responsable de la oficina devuelve el informe.");
        String texto = motivoValido(motivo, "el motivo de la devolución");
        InformeTramite i = informes.findBySolicitudIdAndEstado(s.getId(), InformeTramite.PROPUESTO)
                .orElseThrow(() -> new IllegalStateException("No hay un informe esperando aprobación."));
        i.setEstado(InformeTramite.DEVUELTO);
        i.setRevisadoPorId(usuario.getId());
        i.setFechaRevision(LocalDateTime.now());
        i.setMotivoDevolucion(texto);
        bitacora.funcionario(s, "INFORME_DEVUELTO", s.getEstado(), "Informe devuelto para corregir: " + texto, false, usuario, nombreDependencia(dep));
    }

    @Transactional
    public SolicitudTramite aprobarInforme(Usuario usuario, Long id) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.EN_TRAMITE, "aprobar el informe");
        Integer dep = dependenciaDelPaso(s);
        exigirRol(usuario, dep, ROLES_APROBACION, "Solo un responsable de la oficina aprueba el informe.");
        InformeTramite i = informes.findBySolicitudIdAndEstado(s.getId(), InformeTramite.PROPUESTO)
                .orElseThrow(() -> new IllegalStateException("No hay un informe esperando aprobación."));
        if (consultas.existsBySolicitudIdAndEstado(s.getId(), ConsultaTramite.PENDIENTE)) {
            throw new IllegalStateException("Hay una consulta a otra oficina sin responder: espere la respuesta o retírela antes de aprobar.");
        }
        if (i.getCargadoPorId().equals(usuario.getId())) {
            throw new AccessDeniedException("Quien cargó el informe no puede aprobarlo: lo aprueba otro responsable.");
        }
        i.setEstado(InformeTramite.APROBADO);
        i.setRevisadoPorId(usuario.getId());
        i.setFechaRevision(LocalDateTime.now());

        List<PasoTramite> listaPasos = pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId());
        int ultimo = listaPasos.get(listaPasos.size() - 1).getOrden();
        EstadoSolicitud anterior = s.getEstado();
        if (s.getPasoActual() < ultimo) {
            PasoTramite siguiente = listaPasos.stream().filter(p -> p.getOrden() > s.getPasoActual()).findFirst().orElseThrow();
            s.setPasoActual(siguiente.getOrden());
            s.setPlazoVence(plazos.vencimiento(LocalDate.now(), siguiente.getDiasHabiles()));
            bitacora.funcionario(s, "AVANCE", anterior, "Paso aprobado. Pasa a: " + siguiente.getNombre() + ".", true, usuario, nombreDependencia(dep));
            return s;
        }
        emitir(usuario, s, i, dep);
        return s;
    }

    @Transactional
    public void retroceder(Usuario usuario, Long id, String motivo) {
        SolicitudTramite s = accesible(usuario, id);
        exigirEstado(s, EstadoSolicitud.EN_TRAMITE, "retroceder");
        Integer dep = dependenciaDelPaso(s);
        exigirRol(usuario, dep, ROLES_APROBACION, "Solo un responsable de la oficina devuelve el expediente al paso anterior.");
        if (s.getPasoActual() <= 1) {
            throw new IllegalStateException("El expediente está en el primer paso.");
        }
        if (informes.findBySolicitudIdAndEstado(s.getId(), InformeTramite.PROPUESTO).isPresent()) {
            throw new IllegalStateException("Hay un informe esperando aprobación: apruébelo o devuélvalo primero.");
        }
        String texto = motivoValido(motivo, "el motivo");
        PasoTramite anteriorPaso = pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()).stream()
                .filter(p -> p.getOrden() < s.getPasoActual()).reduce((a, b) -> b).orElseThrow();
        s.setPasoActual(anteriorPaso.getOrden());
        s.setPlazoVence(plazos.vencimiento(LocalDate.now(), anteriorPaso.getDiasHabiles()));
        bitacora.funcionario(s, "RETROCESO", s.getEstado(), "Vuelve al paso " + anteriorPaso.getOrden() + " (" + anteriorPaso.getNombre() + "): " + texto,
                false, usuario, nombreDependencia(dep));
    }

    // ── Archivos ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PortalService.Archivo adjunto(Usuario usuario, Long id, Long adjuntoId) {
        SolicitudTramite s = accesible(usuario, id);
        AdjuntoSolicitud a = adjuntos.findByIdAndSolicitudId(adjuntoId, s.getId()).orElseThrow(() -> new NoSuchElementException("Adjunto inexistente"));
        return new PortalService.Archivo(a.getNombreOriginal(), almacen.leer(a.getRutaAlmacenamiento()));
    }

    @Transactional(readOnly = true)
    public PortalService.Archivo informe(Usuario usuario, Long id, Long informeId) {
        SolicitudTramite s = accesible(usuario, id);
        InformeTramite i = informes.findByIdAndSolicitudId(informeId, s.getId()).orElseThrow(() -> new NoSuchElementException("Informe inexistente"));
        return new PortalService.Archivo(i.getNombreOriginal(), almacen.leer(i.getRutaAlmacenamiento()));
    }

    @Transactional(readOnly = true)
    public PortalService.Archivo emitido(Usuario usuario, Long id) {
        SolicitudTramite s = accesible(usuario, id);
        DocumentoEmitido d = emitidos.findFirstBySolicitudIdOrderByFechaEmisionDesc(s.getId())
                .orElseThrow(() -> new NoSuchElementException("Sin documento emitido"));
        return new PortalService.Archivo(s.getNumeroExpediente() + "_" + d.getCodigoVerificacion() + ".pdf", almacen.leer(d.getRutaAlmacenamiento()));
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    private void emitir(Usuario usuario, SolicitudTramite s, InformeTramite informe, Integer dep) {
        String codigo;
        do {
            codigo = CodigoVerificacion.nuevo();
        } while (emitidos.existsByCodigoVerificacion(codigo));
        LocalDateTime ahora = LocalDateTime.now();
        byte[] original = almacen.leer(informe.getRutaAlmacenamiento());
        if (!AlmacenTramites.sha256(original).equals(informe.getSha256())) {
            throw new IllegalStateException("El PDF del informe no coincide con su huella: no se emite. Avise a la Dirección de TIC.");
        }
        byte[] estampado = EstampadoPdf.estampar(original, new EstampadoPdf.Marca(s.getNumeroExpediente(), codigo,
                configuracion.urlVerificacion(codigo), nombreDependencia(dep), ahora.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))));
        AlmacenTramites.Guardado g = almacen.guardarBytes(estampado, "EMI_" + s.getNumeroExpediente());

        DocumentoEmitido d = new DocumentoEmitido();
        d.setSolicitud(s);
        d.setInformeId(informe.getId());
        d.setCodigoVerificacion(codigo);
        d.setRutaAlmacenamiento(g.nombre());
        d.setSha256(g.sha256());
        d.setEmitidoPorId(usuario.getId());
        d.setFechaEmision(ahora);
        emitidos.save(d);

        EstadoSolicitud anterior = s.getEstado();
        s.setEstado(EstadoSolicitud.FINALIZADA);
        s.setResultado(informe.getResultadoPropuesto());
        s.setFechaFinalizacion(ahora);
        s.setPlazoVence(null);
        bitacora.funcionario(s, "FINALIZACION", anterior, "Trámite finalizado: " + (s.getResultado() == ResultadoTramite.APROBADO ? "aprobado" : "denegado")
                + ". Documento emitido con el código de verificación " + codigo + ".", true, usuario, nombreDependencia(dep));
    }

    // Número de expediente de la serie CUTI de la cabecera de la mesa virtual: comparte la numeración
    // con los expedientes en papel, así ninguno se repite (DocumentoRepository.siguienteCorrelativoCuti)
    private String numeroExpediente(Integer dependenciaRecepcionId) {
        Organigrama organigrama = canalService.organigrama();
        Organigrama.Nodo cabecera = organigrama.cabecera(organigrama.nodo(dependenciaRecepcionId));
        String sigla = cabecera.sigla() != null ? cabecera.sigla() : "MCA";
        int anio = LocalDate.now().getYear();
        String prefijo = String.format("%s-%d-", sigla, anio);
        int numero = documentoRepository.siguienteCorrelativoCuti(cabecera.id(), anio, prefijo + "%");
        return String.format("%s%06d", prefijo, numero);
    }

    // Puede verla quien trabaja en la mesa virtual, en alguna oficina del recorrido o en una oficina consultada
    private SolicitudTramite accesible(Usuario usuario, Long id) {
        SolicitudTramite s = solicitudes.findById(id).orElseThrow(() -> new NoSuchElementException("Solicitud inexistente"));
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TRAMITE);
        boolean ve = deps.contains(s.getTipoTramite().getDependenciaRecepcionId())
                || pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()).stream().anyMatch(p -> deps.contains(p.getDependenciaId()))
                || (!deps.isEmpty() && consultas.existsBySolicitudIdAndDependenciaDestinoIdIn(s.getId(), deps));
        if (!ve) {
            throw new AccessDeniedException("No tiene acceso a esta solicitud.");
        }
        return s;
    }

    private void exigirRol(Usuario usuario, Integer dependenciaId, List<String> roles, String mensaje) {
        if (dependenciaId == null || !solicitudes.dependenciasConRol(usuario.getId(), roles).contains(dependenciaId)) {
            throw new AccessDeniedException(mensaje);
        }
    }

    private static void exigirEstado(SolicitudTramite s, EstadoSolicitud esperado, String accion) {
        if (s.getEstado() != esperado) {
            throw new IllegalStateException("No se puede " + accion + ": la solicitud está " + s.getEstado().getDescripcion().toLowerCase() + ".");
        }
    }

    private Integer dependenciaDelPaso(SolicitudTramite s) {
        if (s.getPasoActual() == null) {
            return null;
        }
        return pasos.findByTipoTramiteIdAndOrden(s.getTipoTramite().getId(), s.getPasoActual()).map(PasoTramite::getDependenciaId).orElse(null);
    }

    // La observada antes de admitirse la observó la mesa; después, la oficina del paso
    private Integer dependenciaQueObservo(SolicitudTramite s) {
        return s.getPasoActual() == null ? s.getTipoTramite().getDependenciaRecepcionId() : dependenciaDelPaso(s);
    }

    private static String motivoValido(String texto, String nombre) {
        String t = PortalService.limpiar(texto);
        if (t.length() < 10) {
            throw new IllegalArgumentException("Escriba " + nombre + " (al menos 10 caracteres).");
        }
        if (t.length() > 2000) {
            throw new IllegalArgumentException("El texto admite hasta 2000 caracteres.");
        }
        return t;
    }

    private Map<Integer, String> nombresDependencias(Collection<Integer> ids) {
        return dependencias.findAllById(new HashSet<>(ids)).stream()
                .collect(Collectors.toMap(Dependencia::getId, d -> d.getSigla() != null ? d.getSigla() + " · " + d.getNombre() : d.getNombre(),
                        (a, b) -> a));
    }

    private String nombreDependencia(Integer id) {
        if (id == null) {
            return null;
        }
        return nombresDependencias(List.of(id)).getOrDefault(id, "-");
    }
}
