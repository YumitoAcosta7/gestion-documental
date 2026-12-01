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

    private static EventoSolicitud evento(Long solicitud, String tipo, LocalDateTime fecha) {
        EventoSolicitud e = new EventoSolicitud();
        e.setSolicitudId(solicitud);
        e.setTipoEvento(tipo);
        e.setFechaHora(fecha);
        return e;
    }
}
