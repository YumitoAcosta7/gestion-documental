package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import py.gov.asuncion.tic.gestion_documental.domain.Dependencia;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.service.FeriadoService;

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

    public record Tablero(LocalDate desde, LocalDate hasta, CalculoMetricas.Resumen resumen,
                          List<CalculoMetricas.FilaOficina> oficinas, List<CalculoMetricas.FilaTipo> tipos,
                          List<CalculoMetricas.FilaPaso> pasos, int maximoAbiertas) {}

    private final SolicitudTramiteRepository solicitudes;
    private final InformeTramiteRepository informes;
    private final EventoSolicitudRepository eventos;
    private final PasoTramiteRepository pasos;
    private final DependenciaRepository dependencias;
    private final FeriadoService feriados;

    public MetricasTramitesService(SolicitudTramiteRepository solicitudes, InformeTramiteRepository informes,
                                   EventoSolicitudRepository eventos, PasoTramiteRepository pasos,
                                   DependenciaRepository dependencias, FeriadoService feriados) {
        this.solicitudes = solicitudes;
        this.informes = informes;
        this.eventos = eventos;
        this.pasos = pasos;
        this.dependencias = dependencias;
        this.feriados = feriados;
    }

    @Transactional(readOnly = true)
    public Tablero tablero(Usuario usuario, LocalDate desde, LocalDate hasta) {
        LocalDate hoy = LocalDate.now();
        List<Integer> deps = solicitudes.dependenciasConRol(usuario.getId(), TramiteInternoService.ROLES_TRAMITE);
        if (deps.isEmpty()) {
            return new Tablero(desde, hasta, CalculoMetricas.resumen(datos(List.of(), desde, hoy), desde, hasta),
                    List.of(), List.of(), List.of(), 0);
        }
        Set<EstadoSolicitud> abiertos = EnumSet.of(EstadoSolicitud.PENDIENTE_PAGO, EstadoSolicitud.PRESENTADA,
                EstadoSolicitud.OBSERVADA, EstadoSolicitud.EN_TRAMITE);
        List<SolicitudTramite> lista = solicitudes.paraMetricas(deps, abiertos, desde.atStartOfDay());
        CalculoMetricas.Datos d = datos(lista, desde, hoy);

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
                maximo);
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
