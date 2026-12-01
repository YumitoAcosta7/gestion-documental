package py.gov.asuncion.tic.gestion_documental.tramite;

import py.gov.asuncion.tic.gestion_documental.service.FeriadoService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

// 📊 Métricas de los trámites mapeados, calculadas a partir de las solicitudes, sus informes y su bitácora.
// Sin base de datos: recibe los datos ya cargados, así se prueba sola (PiezasDelPortalTest).
//
// Definiciones (docs/diseno-piloto-portal-tramites.md §7):
// - Los tiempos se miden en días hábiles (sin fines de semana ni feriados).
// - Tiempo de la oficina = días hábiles del paso, menos los que la solicitud estuvo esperando al contribuyente.
// - Entrada a un paso: la admisión (paso 1) o la aprobación del informe del paso anterior.
// - Salida de un paso: la aprobación de su informe.
public final class CalculoMetricas {

    private CalculoMetricas() {
    }

    // Lapso en que la solicitud esperó al contribuyente (de la observación a su respuesta, o hasta hoy)
    public record Espera(LocalDateTime desde, LocalDateTime hasta) {}

    public record Datos(List<SolicitudTramite> solicitudes, Map<Long, List<InformeTramite>> informes,
                        Map<Long, List<Espera>> esperas, Map<Integer, List<PasoTramite>> pasos,
                        Set<LocalDate> feriados, LocalDate hoy) {

        List<InformeTramite> informesDe(SolicitudTramite s) {
            return informes.getOrDefault(s.getId(), List.of());
        }

        List<Espera> esperasDe(SolicitudTramite s) {
            return esperas.getOrDefault(s.getId(), List.of());
        }

        List<PasoTramite> pasosDe(SolicitudTramite s) {
            return pasos.getOrDefault(s.getTipoTramite().getId(), List.of());
        }
    }

    // La espera del contribuyente se resume con el promedio y la cantidad de observadas: la mayoría no se
    // observa, así que la mediana sería casi siempre cero y escondería las que sí esperaron
    public record Resumen(int iniciadas, int aprobadas, int denegadas, int rechazadas, int desistidas,
                          int abiertas, int vencidas, Double medianaDiasOficina, Double promedioDiasContribuyente,
                          int observadas) {

        public int culminadas() {
            return aprobadas + denegadas + rechazadas + desistidas;
        }
    }

    public record FilaOficina(String oficina, int abiertas, int vencidas, long antiguedadPromedio, long antiguedadMaxima,
                              String masAntigua, Long masAntiguaId) {}

    public record FilaTipo(String tipo, int iniciadas, int aprobadas, int denegadas, int rechazadas, int desistidas,
                           int enCurso, Double medianaDiasOficina) {

        public int culminadas() {
            return aprobadas + denegadas + rechazadas + desistidas;
        }

        public int porcentajeCulminacion() {
            return iniciadas == 0 ? 0 : (int) Math.round(100.0 * Math.min(culminadas(), iniciadas) / iniciadas);
        }
    }

    public record FilaPaso(String tipo, Integer orden, String nombre, String oficina, int plazo, int veces,
                           Double mediana, long maximo, int porcentajeEnPlazo) {}

    // ── Resumen del período ─────────────────────────────────────────────────────────

    public static Resumen resumen(Datos d, LocalDate desde, LocalDate hasta) {
        int iniciadas = 0, aprobadas = 0, denegadas = 0, rechazadas = 0, desistidas = 0, abiertas = 0, vencidas = 0;
        List<Long> oficina = new ArrayList<>();
        List<Long> contribuyente = new ArrayList<>();
        for (SolicitudTramite s : d.solicitudes()) {
            if (enPeriodo(s.getFechaPresentacion(), desde, hasta)) {
                iniciadas++;
            }
            if (s.getEstado().esAbierta()) {
                abiertas++;
                if (s.vencida()) {
                    vencidas++;
                }
            }
            if (!enPeriodo(s.getFechaFinalizacion(), desde, hasta)) {
                continue;
            }
            switch (s.getEstado()) {
                case FINALIZADA -> {
                    if (s.getResultado() == ResultadoTramite.APROBADO) aprobadas++; else denegadas++;
                    LocalDate inicio = s.getFechaPresentacion().toLocalDate();
                    LocalDate fin = s.getFechaFinalizacion().toLocalDate();
                    long espera = diasDeEspera(d.esperasDe(s), inicio, fin, d.feriados(), d.hoy());
                    oficina.add(Math.max(0, habiles(inicio, fin, d.feriados()) - espera));
                    contribuyente.add(espera);
                }
                case RECHAZADA -> rechazadas++;
                case DESISTIDA -> desistidas++;
                default -> { }
            }
        }
        Double promedio = contribuyente.isEmpty() ? null : contribuyente.stream().mapToLong(Long::longValue).average().orElse(0);
        int observadas = (int) contribuyente.stream().filter(x -> x > 0).count();
        return new Resumen(iniciadas, aprobadas, denegadas, rechazadas, desistidas, abiertas, vencidas,
                mediana(oficina), promedio, observadas);
    }

    // ── Abiertas por oficina (foto de hoy) ──────────────────────────────────────────

    // Dónde está cada solicitud abierta: la mesa, la oficina del paso o el contribuyente
    public static List<FilaOficina> porOficina(Datos d, Function<Integer, String> nombreDependencia) {
        Map<String, List<SolicitudTramite>> grupos = new TreeMap<>();
        for (SolicitudTramite s : d.solicitudes()) {
            if (!s.getEstado().esAbierta()) {
                continue;
            }
            grupos.computeIfAbsent(responsable(s, d, nombreDependencia), k -> new ArrayList<>()).add(s);
        }
        List<FilaOficina> filas = new ArrayList<>();
        grupos.forEach((oficina, lista) -> {
            long suma = 0, maxima = -1;
            SolicitudTramite masAntigua = null;
            int vencidas = 0;
            for (SolicitudTramite s : lista) {
                LocalDateTime inicio = s.getFechaPresentacion() != null ? s.getFechaPresentacion() : s.getFechaCreacion();
                long dias = ChronoUnit.DAYS.between(inicio.toLocalDate(), d.hoy());
                suma += dias;
                if (dias > maxima) {
                    maxima = dias;
                    masAntigua = s;
                }
                if (s.vencida()) {
                    vencidas++;
                }
            }
            filas.add(new FilaOficina(oficina, lista.size(), vencidas, Math.round((double) suma / lista.size()), maxima,
                    masAntigua.getNumero(), masAntigua.getId()));
        });
        filas.sort(Comparator.comparingInt(FilaOficina::abiertas).reversed().thenComparing(FilaOficina::oficina));
        return filas;
    }

    static String responsable(SolicitudTramite s, Datos d, Function<Integer, String> nombreDependencia) {
        return switch (s.getEstado()) {
            case PENDIENTE_PAGO -> "Contribuyente: pago pendiente";
            case OBSERVADA -> "Contribuyente: responder observación";
            case PRESENTADA -> nombreDependencia.apply(s.getTipoTramite().getDependenciaRecepcionId());
            default -> d.pasosDe(s).stream().filter(p -> p.getOrden().equals(s.getPasoActual())).findFirst()
                    .map(p -> nombreDependencia.apply(p.getDependenciaId())).orElse("-");
        };
    }

    // ── Iniciados contra culminados por tipo de trámite ────────────────────────────

    public static List<FilaTipo> porTipo(Datos d, LocalDate desde, LocalDate hasta) {
        Map<String, int[]> cuentas = new TreeMap<>();
        Map<String, List<Long>> diasOficina = new HashMap<>();
        for (SolicitudTramite s : d.solicitudes()) {
            String tipo = s.getTipoTramite().getNombre();
            int[] c = cuentas.computeIfAbsent(tipo, k -> new int[6]);
            if (enPeriodo(s.getFechaPresentacion(), desde, hasta)) {
                c[0]++;
                if (s.getEstado().esAbierta()) {
                    c[5]++;
                }
            }
            if (!enPeriodo(s.getFechaFinalizacion(), desde, hasta)) {
                continue;
            }
            switch (s.getEstado()) {
                case FINALIZADA -> {
                    c[s.getResultado() == ResultadoTramite.APROBADO ? 1 : 2]++;
                    LocalDate inicio = s.getFechaPresentacion().toLocalDate();
                    LocalDate fin = s.getFechaFinalizacion().toLocalDate();
                    diasOficina.computeIfAbsent(tipo, k -> new ArrayList<>())
                            .add(Math.max(0, habiles(inicio, fin, d.feriados()) - diasDeEspera(d.esperasDe(s), inicio, fin, d.feriados(), d.hoy())));
                }
                case RECHAZADA -> c[3]++;
                case DESISTIDA -> c[4]++;
                default -> { }
            }
        }
        List<FilaTipo> filas = new ArrayList<>();
        cuentas.forEach((tipo, c) -> filas.add(new FilaTipo(tipo, c[0], c[1], c[2], c[3], c[4], c[5], mediana(diasOficina.get(tipo)))));
        return filas;
    }

    // ── Tiempo de cada paso ─────────────────────────────────────────────────────────

    // Duraciones de oficina (días hábiles) por tipo de trámite y paso; el paso 0 es la mesa virtual
    public static Map<Integer, Map<Integer, List<Long>>> duracionesPorPaso(Datos d, LocalDate desde, LocalDate hasta) {
        Map<Integer, Map<Integer, List<Long>>> resultado = new HashMap<>();
        for (SolicitudTramite s : d.solicitudes()) {
            Map<Integer, List<Long>> porPaso = resultado.computeIfAbsent(s.getTipoTramite().getId(), k -> new TreeMap<>());
            List<Espera> esperas = d.esperasDe(s);
            // Mesa virtual: de la presentación a la admisión
            if (s.getFechaPresentacion() != null && s.getFechaAdmision() != null && enPeriodo(s.getFechaAdmision(), desde, hasta)) {
                porPaso.computeIfAbsent(0, k -> new ArrayList<>()).add(diasDeOficina(s.getFechaPresentacion(), s.getFechaAdmision(), esperas, d));
            }
            List<InformeTramite> aprobados = d.informesDe(s).stream()
                    .filter(i -> InformeTramite.APROBADO.equals(i.getEstado()) && i.getFechaRevision() != null)
                    .sorted(Comparator.comparing(InformeTramite::getFechaRevision)).toList();
            for (InformeTramite i : aprobados) {
                if (!enPeriodo(i.getFechaRevision(), desde, hasta)) {
                    continue;
                }
                LocalDateTime entrada = entradaAlPaso(s, i.getPasoOrden(), i.getFechaRevision(), aprobados);
                if (entrada != null) {
                    porPaso.computeIfAbsent(i.getPasoOrden(), k -> new ArrayList<>()).add(diasDeOficina(entrada, i.getFechaRevision(), esperas, d));
                }
            }
        }
        return resultado;
    }

    // El paso empezó con la admisión (paso 1) o con la aprobación más reciente del paso anterior
    static LocalDateTime entradaAlPaso(SolicitudTramite s, int orden, LocalDateTime antesDe, List<InformeTramite> aprobados) {
        if (orden == 1) {
            return s.getFechaAdmision();
        }
        return aprobados.stream()
                .filter(i -> i.getPasoOrden() == orden - 1 && !i.getFechaRevision().isAfter(antesDe))
                .map(InformeTramite::getFechaRevision).max(Comparator.naturalOrder()).orElse(s.getFechaAdmision());
    }

    public static List<FilaPaso> porPaso(Datos d, LocalDate desde, LocalDate hasta, Map<Integer, TipoTramite> tipos,
                                         Function<Integer, String> nombreDependencia) {
        Map<Integer, Map<Integer, List<Long>>> duraciones = duracionesPorPaso(d, desde, hasta);
        List<FilaPaso> filas = new ArrayList<>();
        for (Map.Entry<Integer, Map<Integer, List<Long>>> porTipo : duraciones.entrySet()) {
            TipoTramite tipo = tipos.get(porTipo.getKey());
            if (tipo == null) {
                continue;
            }
            Map<Integer, PasoTramite> pasos = new HashMap<>();
            d.pasos().getOrDefault(tipo.getId(), List.of()).forEach(p -> pasos.put(p.getOrden(), p));
            porTipo.getValue().forEach((orden, lista) -> {
                if (lista.isEmpty()) {
                    return;
                }
                PasoTramite p = pasos.get(orden);
                int plazo = orden == 0 ? tipo.getDiasAdmision() : (p != null ? p.getDiasHabiles() : 0);
                String nombre = orden == 0 ? "Verificación de requisitos" : (p != null ? p.getNombre() : "Paso " + orden);
                String oficina = nombreDependencia.apply(orden == 0 ? tipo.getDependenciaRecepcionId() : (p != null ? p.getDependenciaId() : null));
                long enPlazo = lista.stream().filter(x -> x <= plazo).count();
                filas.add(new FilaPaso(tipo.getNombre(), orden, nombre, oficina, plazo, lista.size(), mediana(lista),
                        Collections.max(lista), (int) Math.round(100.0 * enPlazo / lista.size())));
            });
        }
        filas.sort(Comparator.comparing(FilaPaso::tipo).thenComparing(FilaPaso::orden));
        return filas;
    }

    // ── Decisiones del período ──────────────────────────────────────────────────────

    // Una decisión que cerró un trámite: quién la propuso, quién la tomó y por qué. Sin datos del contribuyente.
    public record Decision(Long solicitudId, String numero, String tipo, LocalDateTime fecha, String resultado,
                           String propuso, String decidio, String motivo, boolean delContribuyente) {}

    public static final String APROBADO = "Aprobado";
    public static final String DENEGADO = "Denegado";
    public static final String NO_ADMITIDO = "No admitido";
    public static final String DESISTIDO = "Desistido";
    public static final String ARCHIVADO = "Archivado sin respuesta";

    // cierres: los eventos RECHAZO y DESISTIMIENTO de cada solicitud; usuarios: id → "Nombre (usuario)"
    public static List<Decision> decisiones(List<SolicitudTramite> solicitudes, Map<Long, List<InformeTramite>> informes,
                                            Map<Long, List<EventoSolicitud>> cierres, Map<Integer, String> usuarios,
                                            LocalDate desde, LocalDate hasta) {
        List<Decision> lista = new ArrayList<>();
        for (SolicitudTramite s : solicitudes) {
            if (!enPeriodo(s.getFechaFinalizacion(), desde, hasta)) {
                continue;
            }
            String tipo = s.getTipoTramite().getNombre();
            List<EventoSolicitud> eventos = cierres.getOrDefault(s.getId(), List.of());
            switch (s.getEstado()) {
                case FINALIZADA -> {
                    // La decisión final es el informe del último paso que se aprobó
                    InformeTramite i = informes.getOrDefault(s.getId(), List.of()).stream()
                            .filter(x -> InformeTramite.APROBADO.equals(x.getEstado()) && x.getFechaRevision() != null)
                            .max(Comparator.comparing(InformeTramite::getFechaRevision)).orElse(null);
                    lista.add(new Decision(s.getId(), s.getNumero(), tipo, s.getFechaFinalizacion(),
                            s.getResultado() == ResultadoTramite.APROBADO ? APROBADO : DENEGADO,
                            i != null ? usuarios.getOrDefault(i.getCargadoPorId(), "-") : "-",
                            i != null && i.getRevisadoPorId() != null ? usuarios.getOrDefault(i.getRevisadoPorId(), "-") : "-",
                            i != null ? i.getResumen() : "-", false));
                }
                case RECHAZADA -> {
                    EventoSolicitud e = ultimo(eventos, "RECHAZO");
                    lista.add(new Decision(s.getId(), s.getNumero(), tipo, s.getFechaFinalizacion(), NO_ADMITIDO, "-",
                            e != null ? e.getActor() : "-", s.getObservacion(), false));
                }
                case DESISTIDA -> {
                    EventoSolicitud e = ultimo(eventos, "DESISTIMIENTO");
                    boolean contribuyente = e == null || EventoSolicitud.CIUDADANO.equals(e.getActorTipo());
                    // Del contribuyente no se muestra el nombre: el tablero no lleva datos personales
                    lista.add(new Decision(s.getId(), s.getNumero(), tipo, s.getFechaFinalizacion(),
                            contribuyente ? DESISTIDO : ARCHIVADO, "-", contribuyente ? "El contribuyente" : e.getActor(),
                            s.getObservacion(), contribuyente));
                }
                default -> { }
            }
        }
        lista.sort(Comparator.comparing(Decision::fecha).reversed());
        return lista;
    }

    private static EventoSolicitud ultimo(List<EventoSolicitud> eventos, String tipo) {
        EventoSolicitud ultimo = null;
        for (EventoSolicitud e : eventos) {
            if (tipo.equals(e.getTipoEvento())) {
                ultimo = e;
            }
        }
        return ultimo;
    }

    // Resumen por funcionario (dato sensible, solo AUDITOR). Sin ranking: orden alfabético. Una persona es atípica
    // cuando decidió al menos MINIMO_PARA_COMPARAR casos y su proporción de respuestas negativas (denegados y no
    // admitidos) supera al doble de la del área y por al menos 20 puntos. Atípico = revisar casos, no sancionar.
    public record FilaPersona(String persona, int decisiones, int aprobados, int denegados, int noAdmitidos, int archivados,
                              int porcentajeNegativo, boolean atipico) {}

    public record ResumenPersonas(List<FilaPersona> filas, int porcentajeNegativoArea) {}

    public static final int MINIMO_PARA_COMPARAR = 5;

    public static ResumenPersonas porPersona(List<Decision> decisiones) {
        Map<String, int[]> cuentas = new TreeMap<>();
        int total = 0, negativas = 0;
        for (Decision d : decisiones) {
            if (d.delContribuyente() || d.decidio() == null || "-".equals(d.decidio())) {
                continue;
            }
            int[] c = cuentas.computeIfAbsent(d.decidio(), k -> new int[4]);
            switch (d.resultado()) {
                case APROBADO -> c[0]++;
                case DENEGADO -> c[1]++;
                case NO_ADMITIDO -> c[2]++;
                default -> c[3]++;
            }
            total++;
            if (DENEGADO.equals(d.resultado()) || NO_ADMITIDO.equals(d.resultado())) {
                negativas++;
            }
        }
        int area = total == 0 ? 0 : (int) Math.round(100.0 * negativas / total);
        List<FilaPersona> filas = new ArrayList<>();
        cuentas.forEach((persona, c) -> {
            int n = c[0] + c[1] + c[2] + c[3];
            int pct = n == 0 ? 0 : (int) Math.round(100.0 * (c[1] + c[2]) / n);
            boolean atipico = n >= MINIMO_PARA_COMPARAR && pct >= 2 * area && pct >= area + 20;
            filas.add(new FilaPersona(persona, n, c[0], c[1], c[2], c[3], pct, atipico));
        });
        return new ResumenPersonas(filas, area);
    }

    // ── Estimación de la culminación ────────────────────────────────────────────────

    // segunPlazos: lo planificado. segunTiemposReales: con la mediana real de cada paso, cuando hay al menos
    // MUESTRAS_MINIMAS casos; si no, ese paso se cuenta con su plazo. null = depende del contribuyente o ya cerró.
    public record Estimacion(LocalDate segunPlazos, LocalDate segunTiemposReales, boolean usaTiemposReales) {}

    public static final int MUESTRAS_MINIMAS = 3;

    public static Estimacion estimar(SolicitudTramite s, List<PasoTramite> pasos, Map<Integer, List<Long>> duraciones,
                                     List<InformeTramite> informesDeLaSolicitud, Set<LocalDate> feriados, LocalDate hoy) {
        if (s.getEstado() != EstadoSolicitud.PRESENTADA && s.getEstado() != EstadoSolicitud.EN_TRAMITE) {
            return null;
        }
        List<PasoTramite> ordenados = pasos.stream().sorted(Comparator.comparing(PasoTramite::getOrden)).toList();
        int actual = s.getEstado() == EstadoSolicitud.PRESENTADA ? 0 : s.getPasoActual();
        boolean usaReales = false;

        // Paso en curso: el plan es su vencimiento; lo real, lo que le falta a la mediana desde que empezó
        LocalDate plan = s.getPlazoVence() != null && s.getPlazoVence().isAfter(hoy) ? s.getPlazoVence() : hoy;
        LocalDate real = plan;
        List<Long> enCurso = duraciones.getOrDefault(actual, List.of());
        if (enCurso.size() >= MUESTRAS_MINIMAS) {
            LocalDateTime inicio = actual == 0 ? s.getFechaPresentacion()
                    : entradaAlPaso(s, actual, LocalDateTime.of(hoy, java.time.LocalTime.MAX), informesDeLaSolicitud.stream()
                        .filter(i -> InformeTramite.APROBADO.equals(i.getEstado()) && i.getFechaRevision() != null).toList());
            long transcurridos = inicio == null ? 0 : habiles(inicio.toLocalDate(), hoy, feriados);
            real = PlazosHabiles.sumarDiasHabiles(hoy, (int) Math.max(0, Math.round(mediana(enCurso)) - transcurridos), feriados);
            usaReales = true;
        }
        for (PasoTramite p : ordenados) {
            if (p.getOrden() <= actual) {
                continue;
            }
            plan = PlazosHabiles.sumarDiasHabiles(plan, p.getDiasHabiles(), feriados);
            List<Long> lista = duraciones.getOrDefault(p.getOrden(), List.of());
            if (lista.size() >= MUESTRAS_MINIMAS) {
                real = PlazosHabiles.sumarDiasHabiles(real, (int) Math.round(mediana(lista)), feriados);
                usaReales = true;
            } else {
                real = PlazosHabiles.sumarDiasHabiles(real, p.getDiasHabiles(), feriados);
            }
        }
        return new Estimacion(plan, usaReales ? real : null, usaReales);
    }

    // ── Auxiliares ──────────────────────────────────────────────────────────────────

    static long diasDeOficina(LocalDateTime entrada, LocalDateTime salida, List<Espera> esperas, Datos d) {
        LocalDate a = entrada.toLocalDate();
        LocalDate b = salida.toLocalDate();
        return Math.max(0, habiles(a, b, d.feriados()) - diasDeEspera(esperas, a, b, d.feriados(), d.hoy()));
    }

    // Días hábiles transcurridos después de "desde" y hasta "hasta" inclusive (como FeriadoService)
    static long habiles(LocalDate desde, LocalDate hasta, Set<LocalDate> feriados) {
        return hasta.isAfter(desde) ? FeriadoService.diasHabilesEntre(desde, hasta, feriados) : 0;
    }

    // Días hábiles de espera del contribuyente dentro de [desde, hasta]
    static long diasDeEspera(List<Espera> esperas, LocalDate desde, LocalDate hasta, Set<LocalDate> feriados, LocalDate hoy) {
        long total = 0;
        for (Espera e : esperas) {
            LocalDate a = e.desde().toLocalDate();
            LocalDate b = e.hasta() != null ? e.hasta().toLocalDate() : hoy;
            LocalDate inicio = a.isAfter(desde) ? a : desde;
            LocalDate fin = b.isBefore(hasta) ? b : hasta;
            total += habiles(inicio, fin, feriados);
        }
        return total;
    }

    static boolean enPeriodo(LocalDateTime fecha, LocalDate desde, LocalDate hasta) {
        if (fecha == null) {
            return false;
        }
        LocalDate f = fecha.toLocalDate();
        return !f.isBefore(desde) && !f.isAfter(hasta);
    }

    static Double mediana(List<Long> valores) {
        if (valores == null || valores.isEmpty()) {
            return null;
        }
        List<Long> v = new ArrayList<>(valores);
        Collections.sort(v);
        int n = v.size();
        return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2.0;
    }
}
