package py.gov.asuncion.tic.gestion_documental.tramite;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

// Tablero y estimación con datos conocidos. Noviembre de 2026: el lunes es el 2, el 9, el 16, el 23 y el 30.
class MetricasTramitesTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 11, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 11, 30);
    private static final LocalDate HOY = LocalDate.of(2026, 12, 1);

    private static LocalDateTime dia(int mes, int d) {
        return LocalDateTime.of(2026, mes, d, 10, 0);
    }

    private static TipoTramite tipo() {
        TipoTramite t = new TipoTramite();
        t.setId(1);
        t.setNombre("Uso de suelo");
        t.setDependenciaRecepcionId(13);
        t.setDiasAdmision(2);
        return t;
    }

    private static PasoTramite paso(int orden, int dep, int dias) {
        PasoTramite p = new PasoTramite();
        p.setTipoTramiteId(1);
        p.setOrden(orden);
        p.setNombre("Paso " + orden);
        p.setDependenciaId(dep);
        p.setDiasHabiles(dias);
        return p;
    }

    private static SolicitudTramite solicitud(long id, EstadoSolicitud estado, LocalDateTime presentada) {
        SolicitudTramite s = new SolicitudTramite();
        s.setId(id);
        s.setNumero("SOL-2026-00000" + id);
        s.setTipoTramite(tipo());
        s.setEstado(estado);
        s.setFechaCreacion(presentada);
        s.setFechaPresentacion(presentada);
        return s;
    }

    private static InformeTramite aprobado(long solicitudId, int paso, LocalDateTime revision) {
        InformeTramite i = new InformeTramite();
        i.setSolicitudId(solicitudId);
        i.setPasoOrden(paso);
        i.setEstado(InformeTramite.APROBADO);
        i.setFechaRevision(revision);
        i.setCargadoPorId(1);
        return i;
    }

    // A: finalizada aprobada, con un día hábil esperando al contribuyente en el paso 1
    // B: en el paso 1, vencida. C: no admitida.
    private static CalculoMetricas.Datos datos() {
        SolicitudTramite a = solicitud(1, EstadoSolicitud.FINALIZADA, dia(11, 2));
        a.setFechaAdmision(dia(11, 3));
        a.setFechaFinalizacion(dia(11, 10));
        a.setResultado(ResultadoTramite.APROBADO);

        SolicitudTramite b = solicitud(2, EstadoSolicitud.EN_TRAMITE, dia(11, 20));
        b.setFechaAdmision(dia(11, 23));
        b.setPasoActual(1);
        b.setPlazoVence(LocalDate.of(2026, 11, 25));

        SolicitudTramite c = solicitud(3, EstadoSolicitud.RECHAZADA, dia(11, 12));
        c.setFechaFinalizacion(dia(11, 13));

        return new CalculoMetricas.Datos(List.of(a, b, c),
                Map.of(1L, List.of(aprobado(1, 1, dia(11, 5)), aprobado(1, 2, dia(11, 10)))),
                Map.of(1L, List.of(new CalculoMetricas.Espera(dia(11, 4), dia(11, 5)))),
                Map.of(1, List.of(paso(1, 13, 2), paso(2, 14, 3))), Set.of(), HOY);
    }

    @Test
    void resumenSeparaElTiempoDeLaOficinaDelDelContribuyente() {
        var r = CalculoMetricas.resumen(datos(), DESDE, HASTA);
        assertEquals(3, r.iniciadas());
        assertEquals(1, r.aprobadas());
        assertEquals(1, r.rechazadas());
        assertEquals(2, r.culminadas());
        assertEquals(1, r.abiertas());
        assertEquals(1, r.vencidas());
        // Del lunes 2 al martes 10: 6 días hábiles, 1 esperando al contribuyente
        assertEquals(5.0, r.medianaDiasOficina());
        assertEquals(1.0, r.promedioDiasContribuyente());
        assertEquals(1, r.observadas());
    }

    @Test
    void porOficinaUbicaCadaAbiertaEnQuienLaTiene() {
        var filas = CalculoMetricas.porOficina(datos(), id -> "Dep " + id);
        assertEquals(1, filas.size());
        assertEquals("Dep 13", filas.get(0).oficina());
        assertEquals(1, filas.get(0).abiertas());
        assertEquals(1, filas.get(0).vencidas());
        assertEquals(11, filas.get(0).antiguedadMaxima(), "del 20/11 al 01/12");
        assertEquals("SOL-2026-000002", filas.get(0).masAntigua());
    }

    @Test
    void porTipoCuentaIniciadosContraCulminados() {
        var f = CalculoMetricas.porTipo(datos(), DESDE, HASTA).get(0);
        assertEquals(3, f.iniciadas());
        assertEquals(2, f.culminadas());
        assertEquals(1, f.enCurso());
        assertEquals(67, f.porcentajeCulminacion());
    }

    @Test
    void duracionDeCadaPasoDescuentaLaEsperaDelContribuyente() {
        var porPaso = CalculoMetricas.duracionesPorPaso(datos(), DESDE, HASTA).get(1);
        assertEquals(List.of(1L, 1L), porPaso.get(0), "mesa: A del 2 al 3, B del viernes 20 al lunes 23");
        assertEquals(List.of(1L), porPaso.get(1), "paso 1 de A: 2 días hábiles menos 1 de espera");
        assertEquals(List.of(3L), porPaso.get(2), "paso 2 de A: viernes 6, lunes 9 y martes 10");
    }

    @Test
    void filaDePasoComparaConElPlazo() {
        var filas = CalculoMetricas.porPaso(datos(), DESDE, HASTA, Map.of(1, tipo()), id -> "Dep " + id);
        var paso2 = filas.stream().filter(f -> f.orden() == 2).findFirst().orElseThrow();
        assertEquals(3, paso2.plazo());
        assertEquals(3.0, paso2.mediana());
        assertEquals(100, paso2.porcentajeEnPlazo());
        assertEquals("Dep 14", paso2.oficina());
    }

    @Test
    void estimacionSegunPlazosYSegunTiemposReales() {
        SolicitudTramite s = solicitud(9, EstadoSolicitud.EN_TRAMITE, dia(11, 27));
        s.setFechaAdmision(dia(11, 30));
        s.setPasoActual(1);
        s.setPlazoVence(LocalDate.of(2026, 12, 2));
        var e = CalculoMetricas.estimar(s, List.of(paso(1, 13, 2), paso(2, 14, 3)),
                Map.of(1, List.of(2L, 2L, 2L), 2, List.of(1L, 1L, 1L)), List.of(), Set.of(), HOY);
        // Plazos: vence el 02/12 y el paso 2 suma 3 días hábiles (jueves 3, viernes 4, lunes 7)
        assertEquals(LocalDate.of(2026, 12, 7), e.segunPlazos());
        // Real: al paso 1 le queda 1 día (mediana 2, ya pasó 1) y el paso 2 tarda 1
        assertEquals(LocalDate.of(2026, 12, 3), e.segunTiemposReales());
        assertTrue(e.usaTiemposReales());
    }

    @Test
    void sinSuficientesCasosNoSeInventaUnTiempoReal() {
        SolicitudTramite s = solicitud(9, EstadoSolicitud.PRESENTADA, dia(11, 30));
        s.setPlazoVence(LocalDate.of(2026, 12, 2));
        var e = CalculoMetricas.estimar(s, List.of(paso(1, 13, 2)), Map.of(1, List.of(5L)), List.of(), Set.of(), HOY);
        assertEquals(LocalDate.of(2026, 12, 4), e.segunPlazos());
        assertNull(e.segunTiemposReales());
    }

    @Test
    void sinEstimacionCuandoDependeDelContribuyenteOYaTermino() {
        SolicitudTramite s = solicitud(9, EstadoSolicitud.OBSERVADA, dia(11, 30));
        assertNull(CalculoMetricas.estimar(s, List.of(), Map.of(), List.of(), Set.of(), HOY));
        s.setEstado(EstadoSolicitud.FINALIZADA);
        assertNull(CalculoMetricas.estimar(s, List.of(), Map.of(), List.of(), Set.of(), HOY));
    }

    @Test
    void lasEsperasSeArmanDeLaBitacora() {
        EventoSolicitud o1 = evento(1L, "OBSERVACION", dia(11, 4));
        EventoSolicitud r1 = evento(1L, "RESPUESTA_OBSERVACION", dia(11, 6));
        EventoSolicitud o2 = evento(1L, "OBSERVACION", dia(11, 20));
        var esperas = MetricasTramitesService.esperas(List.of(o1, r1, o2)).get(1L);
        assertEquals(2, esperas.size());
        assertEquals(dia(11, 6), esperas.get(0).hasta());
        assertNull(esperas.get(1).hasta(), "sigue esperando");
    }

    // ── Decisiones ──────────────────────────────────────────────────────────────────

    private static List<CalculoMetricas.Decision> decisionesDeEjemplo() {
        CalculoMetricas.Datos d = datos();
        // Solicitud 3 (no admitida) la rechazó la mesa; se agrega una desistida por el contribuyente y una archivada
        SolicitudTramite desistida = solicitud(4, EstadoSolicitud.DESISTIDA, dia(11, 14));
        desistida.setFechaFinalizacion(dia(11, 16));
        desistida.setObservacion("Ya no lo necesito");
        SolicitudTramite archivada = solicitud(5, EstadoSolicitud.DESISTIDA, dia(11, 14));
        archivada.setFechaFinalizacion(dia(11, 28));
        archivada.setObservacion("Sin respuesta a la observación dentro del plazo");
        d.solicitudes().stream().filter(s -> s.getId() == 3).findFirst().orElseThrow().setObservacion("Falta el plano");

        List<SolicitudTramite> todas = new ArrayList<>(d.solicitudes());
        todas.add(desistida);
        todas.add(archivada);
        Map<Long, List<InformeTramite>> informes = new HashMap<>(d.informes());
        InformeTramite revisado = informes.get(1L).get(1);
        revisado.setRevisadoPorId(2);
        revisado.setResumen("Zona comercial: permitido");
        Map<Long, List<EventoSolicitud>> cierres = Map.of(
                3L, List.of(eventoDe(3L, "RECHAZO", "FUNCIONARIO", "Mesa Demo (mesa)")),
                4L, List.of(eventoDe(4L, "DESISTIMIENTO", "CIUDADANO", "Juan Pérez (C.I. 123)")),
                5L, List.of(eventoDe(5L, "DESISTIMIENTO", "FUNCIONARIO", "Técnica Demo (tecnico)")));
        return CalculoMetricas.decisiones(todas, informes, cierres,
                Map.of(1, "Técnica Demo (tecnico)", 2, "Jefe Demo (jefe)"), DESDE, HASTA);
    }

    @Test
    void cadaDecisionDiceQuienPropusoQuienDecidioYPorQue() {
        var lista = decisionesDeEjemplo();
        assertEquals(4, lista.size(), "la abierta no es una decisión");
        var aprobada = lista.stream().filter(x -> x.numero().endsWith("1")).findFirst().orElseThrow();
        assertEquals(CalculoMetricas.APROBADO, aprobada.resultado());
        assertEquals("Técnica Demo (tecnico)", aprobada.propuso());
        assertEquals("Jefe Demo (jefe)", aprobada.decidio());
        assertEquals("Zona comercial: permitido", aprobada.motivo());

        var noAdmitida = lista.stream().filter(x -> x.numero().endsWith("3")).findFirst().orElseThrow();
        assertEquals(CalculoMetricas.NO_ADMITIDO, noAdmitida.resultado());
        assertEquals("Mesa Demo (mesa)", noAdmitida.decidio());
        assertEquals("Falta el plano", noAdmitida.motivo());

        assertEquals(LocalDate.of(2026, 11, 28), lista.get(0).fecha().toLocalDate(), "las más recientes primero");
    }

    @Test
    void elContribuyenteNoApareceConSuNombre() {
        var desistida = decisionesDeEjemplo().stream().filter(x -> x.numero().endsWith("4")).findFirst().orElseThrow();
        assertEquals(CalculoMetricas.DESISTIDO, desistida.resultado());
        assertEquals("El contribuyente", desistida.decidio());
        assertTrue(desistida.delContribuyente());
        var archivada = decisionesDeEjemplo().stream().filter(x -> x.numero().endsWith("5")).findFirst().orElseThrow();
        assertEquals(CalculoMetricas.ARCHIVADO, archivada.resultado());
        assertEquals("Técnica Demo (tecnico)", archivada.decidio());
    }

    @Test
    void resumenPorPersonaSinElContribuyenteYConTasas() {
        var r = CalculoMetricas.porPersona(decisionesDeEjemplo());
        assertEquals(List.of("Jefe Demo (jefe)", "Mesa Demo (mesa)", "Técnica Demo (tecnico)"),
                r.filas().stream().map(CalculoMetricas.FilaPersona::persona).toList(), "orden alfabético, sin el contribuyente");
        assertEquals(33, r.porcentajeNegativoArea(), "1 negativa (no admitida) de 3 decisiones de funcionarios");
        assertTrue(r.filas().stream().noneMatch(CalculoMetricas.FilaPersona::atipico), "con pocos casos no se marca a nadie");
    }

    @Test
    void atipicoSoloConCasosSuficientesYMuyPorEncimaDelArea() {
        List<CalculoMetricas.Decision> lista = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            lista.add(decision("Ana (ana)", CalculoMetricas.APROBADO));
        }
        for (int i = 0; i < 6; i++) {
            lista.add(decision("Beto (beto)", i < 4 ? CalculoMetricas.DENEGADO : CalculoMetricas.APROBADO));
        }
        lista.add(decision("Caro (caro)", CalculoMetricas.DENEGADO));
        var r = CalculoMetricas.porPersona(lista);
        var beto = r.filas().stream().filter(f -> f.persona().startsWith("Beto")).findFirst().orElseThrow();
        var caro = r.filas().stream().filter(f -> f.persona().startsWith("Caro")).findFirst().orElseThrow();
        assertEquals(19, r.porcentajeNegativoArea(), "5 de 27");
        assertTrue(beto.atipico(), "4 de 6 (67 %) contra 19 % del área");
        assertFalse(caro.atipico(), "100 %, pero una sola decisión no alcanza para comparar");
    }

    private static CalculoMetricas.Decision decision(String quien, String resultado) {
        return new CalculoMetricas.Decision(1L, "SOL", "Uso de suelo", dia(11, 10), resultado, "-", quien, "motivo", false);
    }

    private static EventoSolicitud eventoDe(Long solicitud, String tipo, String actorTipo, String actor) {
        EventoSolicitud e = evento(solicitud, tipo, dia(11, 20));
        e.setActorTipo(actorTipo);
        e.setActor(actor);
        return e;
    }

    private static EventoSolicitud evento(Long solicitud, String tipo, LocalDateTime fecha) {
        EventoSolicitud e = new EventoSolicitud();
        e.setSolicitudId(solicitud);
        e.setTipoEvento(tipo);
        e.setFechaHora(fecha);
        return e;
    }
}
