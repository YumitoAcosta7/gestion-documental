package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaSistema;
import py.gov.asuncion.tic.gestion_documental.domain.Dependencia;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.AuditoriaSistemaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.AuditoriaService;
import py.gov.asuncion.tic.gestion_documental.service.FeriadoService;
import py.gov.asuncion.tic.gestion_documental.service.PoliticaAcceso;
import py.gov.asuncion.tic.gestion_documental.service.ReporteCsv;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

// 📊 Tablero de los trámites mapeados y estimación de la culminación (docs/diseno-piloto-portal-tramites.md §7).
// Carga los datos de una vez y delega el cálculo en CalculoMetricas. Cada funcionario ve lo de las
// dependencias por las que actúa (el mismo ámbito que la bandeja de trámites).
@Service
public class MetricasTramitesService {

    // Período sobre el que se mide cuánto tardan de verdad los pasos, para estimar
    static final int DIAS_HISTORIA_ESTIMACION = 180;

    static final List<String> EVENTOS_DE_ESPERA = List.of("OBSERVACION", "RESPUESTA_OBSERVACION", "DESISTIMIENTO", "RECHAZO");

    // Filtros de la lista de decisiones; null = todos
    public record Filtro(String resultado, String persona, String tipo) {

        public static final Filtro TODOS = new Filtro(null, null, null);

        boolean acepta(CalculoMetricas.Decision d) {
            return (vacio(resultado) || resultado.equals(d.resultado()))
                    && (vacio(persona) || persona.equals(d.decidio()) || persona.equals(d.propuso()))
                    && (vacio(tipo) || tipo.equals(d.tipo()));
        }

        private static boolean vacio(String s) {
            return s == null || s.isBlank();
        }
    }

    public record Tablero(LocalDate desde, LocalDate hasta, CalculoMetricas.Resumen resumen,
                          List<CalculoMetricas.FilaOficina> oficinas, List<CalculoMetricas.FilaTipo> tipos,
                          List<CalculoMetricas.FilaPaso> pasos, int maximoAbiertas,
                          List<CalculoMetricas.Decision> decisiones, Filtro filtro,
                          List<String> personas, List<String> nombresTipos) {}

    // Quienes trabajan los trámites ven las decisiones de su área; el auditor, las de su ámbito
    static final List<String> ROLES_TABLERO = List.of("MESA_ENTRADA", "RESPONSABLE", "OPERADOR", "AUDITOR");

    private final SolicitudTramiteRepository solicitudes;
    private final InformeTramiteRepository informes;
    private final EventoSolicitudRepository eventos;
    private final PasoTramiteRepository pasos;
    private final DependenciaRepository dependencias;
    private final FeriadoService feriados;
    private final UsuarioRepository usuarios;
    private final PoliticaAcceso politicaAcceso;
    private final AuditoriaSistemaRepository auditoriaSistema;

    public MetricasTramitesService(SolicitudTramiteRepository solicitudes, InformeTramiteRepository informes,
                                   EventoSolicitudRepository eventos, PasoTramiteRepository pasos,
                                   DependenciaRepository dependencias, FeriadoService feriados, UsuarioRepository usuarios,
                                   PoliticaAcceso politicaAcceso, AuditoriaSistemaRepository auditoriaSistema) {
        this.solicitudes = solicitudes;
        this.informes = informes;
        this.eventos = eventos;
        this.pasos = pasos;
        this.dependencias = dependencias;
        this.feriados = feriados;
        this.usuarios = usuarios;
        this.politicaAcceso = politicaAcceso;
        this.auditoriaSistema = auditoriaSistema;
    }

    // ── Decisiones: lista del área, resumen por funcionario y exportación ─────────

    // Resumen por funcionario: dato sensible. Exige VER_DECISIONES y deja la consulta en la auditoría del sistema.
    @Transactional
    public CalculoMetricas.ResumenPersonas resumenPorFuncionario(Usuario usuario, LocalDate desde, LocalDate hasta) {
        politicaAcceso.exigir(usuario, Accion.VER_DECISIONES, "Solo el rol de auditor de trámites ve las decisiones por funcionario.");
        List<CalculoMetricas.Decision> lista = decisiones(usuario, desde, hasta);
        registrar(usuario, "CONSULTA_DECISIONES_POR_FUNCIONARIO", "Período " + desde + " a " + hasta + ": " + lista.size() + " decisiones");
        return CalculoMetricas.porPersona(lista);
    }

    // CSV para Excel, sin datos del contribuyente. Exige VER_DECISIONES y queda registrado.
    @Transactional
    public byte[] exportarDecisiones(Usuario usuario, LocalDate desde, LocalDate hasta, Filtro filtro) {
        politicaAcceso.exigir(usuario, Accion.VER_DECISIONES, "Solo el rol de auditor de trámites exporta las decisiones.");
        List<CalculoMetricas.Decision> lista = decisiones(usuario, desde, hasta).stream().filter(filtro::acepta).toList();
        registrar(usuario, "EXPORTACION_DECISIONES", "Período " + desde + " a " + hasta
                + (filtro.resultado() != null && !filtro.resultado().isBlank() ? ", resultado " + filtro.resultado() : "")
                + (filtro.persona() != null && !filtro.persona().isBlank() ? ", persona " + filtro.persona() : "")
                + (filtro.tipo() != null && !filtro.tipo().isBlank() ? ", trámite " + filtro.tipo() : "")
                + ": " + lista.size() + " filas");
        List<List<String>> filas = new ArrayList<>();
        filas.add(List.of("Solicitud", "Trámite", "Fecha", "Resultado", "Propuso", "Decidió", "Motivo"));
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        // "-" (no hubo propuesta) va como celda vacía: celda() lo tomaría por fórmula y lo exportaría como "'-"
        lista.forEach(d -> filas.add(List.of(d.numero(), d.tipo(), d.fecha().format(f), d.resultado(), sinGuion(d.propuso()),
                sinGuion(d.decidio()), d.motivo() == null ? "" : d.motivo())));
        String cuerpo = filas.stream().map(fila -> fila.stream().map(ReporteCsv::celda).collect(Collectors.joining(";")))
                .collect(Collectors.joining("\r\n", "﻿", "\r\n"));
        return cuerpo.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private List<CalculoMetricas.Decision> decisiones(Usuario usuario, LocalDate desde, LocalDate hasta) {
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TABLERO);
        if (deps.isEmpty()) {
            return List.of();
        }
        // La consulta también trae las abiertas, que no cuentan: una decisión es un cierre dentro del período
        List<SolicitudTramite> lista = solicitudes.paraMetricas(deps, EnumSet.of(EstadoSolicitud.PENDIENTE_PAGO, EstadoSolicitud.PRESENTADA,
                EstadoSolicitud.OBSERVADA, EstadoSolicitud.EN_TRAMITE), desde.atStartOfDay());
        return decisiones(lista, desde, hasta);
    }

    private List<CalculoMetricas.Decision> decisiones(List<SolicitudTramite> lista, LocalDate desde, LocalDate hasta) {
        List<Long> ids = lista.stream().map(SolicitudTramite::getId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, List<InformeTramite>> porSolicitud = new HashMap<>();
        Set<Integer> idsUsuarios = new HashSet<>();
        informes.findBySolicitudIdIn(ids).forEach(i -> {
            porSolicitud.computeIfAbsent(i.getSolicitudId(), k -> new ArrayList<>()).add(i);
            idsUsuarios.add(i.getCargadoPorId());
            if (i.getRevisadoPorId() != null) {
                idsUsuarios.add(i.getRevisadoPorId());
            }
        });
        Map<Long, List<EventoSolicitud>> cierres = new HashMap<>();
        eventos.findBySolicitudIdInAndTipoEventoInOrderByFechaHoraAscIdAsc(ids, List.of("RECHAZO", "DESISTIMIENTO"))
                .forEach(e -> cierres.computeIfAbsent(e.getSolicitudId(), k -> new ArrayList<>()).add(e));
        // El mismo formato que la bitácora ("Nombre (usuario)"), así una persona es una sola clave
        Map<Integer, String> nombres = usuarios.findAllById(idsUsuarios).stream()
                .collect(Collectors.toMap(Usuario::getId, u -> u.getNombreCompleto() + " (" + u.getUsername() + ")"));
        return CalculoMetricas.decisiones(lista, porSolicitud, cierres, nombres, desde, hasta);
    }

    private static String sinGuion(String valor) {
        return valor == null || "-".equals(valor) ? "" : valor;
    }

    private void registrar(Usuario usuario, String accion, String detalle) {
        auditoriaSistema.marcarIp(AuditoriaService.ipDeLaPeticion());
        auditoriaSistema.save(AuditoriaSistema.builder()
                .usuario(usuario)
                .accion(accion)
                .entidad("TRAMITES")
                .detalle(detalle)
                .build());
    }

    @Transactional(readOnly = true)
    public Tablero tablero(Usuario usuario, LocalDate desde, LocalDate hasta) {
        return tablero(usuario, desde, hasta, Filtro.TODOS);
    }

    @Transactional(readOnly = true)
    public Tablero tablero(Usuario usuario, LocalDate desde, LocalDate hasta, Filtro filtro) {
        LocalDate hoy = LocalDate.now();
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), ROLES_TABLERO);
        if (deps.isEmpty()) {
            return new Tablero(desde, hasta, CalculoMetricas.resumen(datos(List.of(), desde, hoy), desde, hasta),
                    List.of(), List.of(), List.of(), 0, List.of(), filtro, List.of(), List.of());
        }
        Set<EstadoSolicitud> abiertos = EnumSet.of(EstadoSolicitud.PENDIENTE_PAGO, EstadoSolicitud.PRESENTADA,
                EstadoSolicitud.OBSERVADA, EstadoSolicitud.EN_TRAMITE);
        List<SolicitudTramite> lista = solicitudes.paraMetricas(deps, abiertos, desde.atStartOfDay());
        CalculoMetricas.Datos d = datos(lista, desde, hoy);
        List<CalculoMetricas.Decision> todas = decisiones(lista, desde, hasta);
        TreeSet<String> personas = new TreeSet<>();
        TreeSet<String> nombresTipos = new TreeSet<>();
        todas.forEach(x -> {
            if (!x.delContribuyente() && !"-".equals(x.decidio())) {
                personas.add(x.decidio());
            }
            if (!"-".equals(x.propuso())) {
                personas.add(x.propuso());
            }
            nombresTipos.add(x.tipo());
        });

        Map<Integer, TipoTramite> tipos = new HashMap<>();
        lista.forEach(s -> tipos.put(s.getTipoTramite().getId(), s.getTipoTramite()));
        Set<Integer> idsDeps = new HashSet<>();
        tipos.values().forEach(t -> idsDeps.add(t.getDependenciaRecepcionId()));
        d.pasos().values().forEach(ps -> ps.forEach(p -> idsDeps.add(p.getDependenciaId())));
        Map<Integer, String> nombres = dependencias.findAllById(idsDeps).stream()
                .collect(Collectors.toMap(Dependencia::getId, x -> x.getSigla() != null ? x.getSigla() + " · " + x.getNombre() : x.getNombre()));

        List<CalculoMetricas.FilaOficina> oficinas = CalculoMetricas.porOficina(d, id -> nombres.getOrDefault(id, "-"));
        int maximo = oficinas.stream().mapToInt(CalculoMetricas.FilaOficina::abiertas).max().orElse(0);
        return new Tablero(desde, hasta, CalculoMetricas.resumen(d, desde, hasta), oficinas,
                CalculoMetricas.porTipo(d, desde, hasta), CalculoMetricas.porPaso(d, desde, hasta, tipos, id -> nombres.getOrDefault(id, "-")),
                maximo, todas.stream().filter(filtro::acepta).toList(), filtro, List.copyOf(personas), List.copyOf(nombresTipos));
    }

    // Fecha estimada de culminación de una solicitud: con los plazos y con lo que tardan de verdad los pasos
    @Transactional(readOnly = true)
    public CalculoMetricas.Estimacion estimacion(SolicitudTramite s) {
        if (s.getEstado() != EstadoSolicitud.PRESENTADA && s.getEstado() != EstadoSolicitud.EN_TRAMITE) {
            return null;
        }
        LocalDate hoy = LocalDate.now();
        LocalDate desde = hoy.minusDays(DIAS_HISTORIA_ESTIMACION);
        List<SolicitudTramite> historia = solicitudes.admitidasDesde(s.getTipoTramite().getId(), desde.atStartOfDay());
        CalculoMetricas.Datos d = datos(historia, desde, hoy);
        Map<Integer, List<Long>> duraciones = CalculoMetricas.duracionesPorPaso(d, desde, hoy)
                .getOrDefault(s.getTipoTramite().getId(), Map.of());
        List<InformeTramite> propios = informes.findBySolicitudIdIn(List.of(s.getId()));
        Set<LocalDate> proximos = feriados.feriadosEntre(hoy.minusYears(1), hoy.plusYears(2));
        return CalculoMetricas.estimar(s, pasos.findByTipoTramiteIdOrderByOrdenAsc(s.getTipoTramite().getId()),
                duraciones, propios, proximos, hoy);
    }

    private CalculoMetricas.Datos datos(List<SolicitudTramite> lista, LocalDate desde, LocalDate hoy) {
        List<Long> ids = lista.stream().map(SolicitudTramite::getId).toList();
        Map<Long, List<InformeTramite>> porSolicitud = new HashMap<>();
        Map<Long, List<CalculoMetricas.Espera>> esperas = new HashMap<>();
        Map<Integer, List<PasoTramite>> porTipo = new HashMap<>();
        if (!ids.isEmpty()) {
            informes.findBySolicitudIdIn(ids).forEach(i -> porSolicitud.computeIfAbsent(i.getSolicitudId(), k -> new ArrayList<>()).add(i));
            esperas = esperas(eventos.findBySolicitudIdInAndTipoEventoInOrderByFechaHoraAscIdAsc(ids, EVENTOS_DE_ESPERA));
            Set<Integer> tipoIds = lista.stream().map(s -> s.getTipoTramite().getId()).collect(Collectors.toSet());
            pasos.findByTipoTramiteIdIn(tipoIds).forEach(p -> porTipo.computeIfAbsent(p.getTipoTramiteId(), k -> new ArrayList<>()).add(p));
        }
        // Feriados del período medido más un margen: una solicitud vieja todavía abierta también cuenta
        Set<LocalDate> fer = feriados.feriadosEntre(desde.minusYears(1), hoy.plusDays(1));
        return new CalculoMetricas.Datos(lista, porSolicitud, esperas, porTipo, fer, hoy);
    }

    // Cada observación abre una espera del contribuyente; la cierra su respuesta, o el cierre de la solicitud
    static Map<Long, List<CalculoMetricas.Espera>> esperas(List<EventoSolicitud> eventosOrdenados) {
        Map<Long, List<CalculoMetricas.Espera>> resultado = new HashMap<>();
        Map<Long, java.time.LocalDateTime> abiertas = new HashMap<>();
        for (EventoSolicitud e : eventosOrdenados) {
            if ("OBSERVACION".equals(e.getTipoEvento())) {
                abiertas.putIfAbsent(e.getSolicitudId(), e.getFechaHora());
            } else if (abiertas.containsKey(e.getSolicitudId())) {
                resultado.computeIfAbsent(e.getSolicitudId(), k -> new ArrayList<>())
                        .add(new CalculoMetricas.Espera(abiertas.remove(e.getSolicitudId()), e.getFechaHora()));
            }
        }
        abiertas.forEach((id, desde) -> resultado.computeIfAbsent(id, k -> new ArrayList<>()).add(new CalculoMetricas.Espera(desde, null)));
        return resultado;
    }
}
