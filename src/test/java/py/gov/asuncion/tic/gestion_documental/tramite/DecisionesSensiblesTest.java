package py.gov.asuncion.tic.gestion_documental.tramite;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaSistema;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.AuditoriaSistemaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.DependenciaRepository;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.FeriadoService;
import py.gov.asuncion.tic.gestion_documental.service.PoliticaAcceso;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

// Datos sensibles de las decisiones: sin el permiso no hay resumen por persona ni exportación, y cada
// consulta o exportación queda en la auditoría del sistema. El CSV no lleva datos del contribuyente.
class DecisionesSensiblesTest {

    private final SolicitudTramiteRepository solicitudes = mock(SolicitudTramiteRepository.class);
    private final InformeTramiteRepository informes = mock(InformeTramiteRepository.class);
    private final EventoSolicitudRepository eventos = mock(EventoSolicitudRepository.class);
    private final PasoTramiteRepository pasos = mock(PasoTramiteRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final PoliticaAcceso politica = mock(PoliticaAcceso.class);
    private final AuditoriaSistemaRepository auditoria = mock(AuditoriaSistemaRepository.class);
    private final MetricasTramitesService servicio = new MetricasTramitesService(solicitudes, informes, eventos, pasos,
            mock(DependenciaRepository.class), mock(FeriadoService.class), usuarios, politica, auditoria);

    private final Usuario auditor = new Usuario();
    private static final LocalDate DESDE = LocalDate.of(2026, 11, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 11, 30);

    @BeforeEach
    void preparar() {
        auditor.setId(9);
        auditor.setUsername("auditora");
        auditor.setNombreCompleto("Auditora");
        when(solicitudes.dependenciasConRol(eq(9), any())).thenReturn(List.of(13));

        TipoTramite tipo = new TipoTramite();
        tipo.setId(1);
        tipo.setNombre("Uso de suelo");
        Ciudadano c = new Ciudadano();
        c.setDocumentoIdentidad("4123456");
        c.setNombres("María");
        c.setApellidos("Contribuyente");
        SolicitudTramite s = new SolicitudTramite();
        s.setId(1L);
        s.setNumero("SOL-2026-000001");
        s.setTipoTramite(tipo);
        s.setCiudadano(c);
        s.setEstado(EstadoSolicitud.RECHAZADA);
        s.setFechaPresentacion(LocalDateTime.of(2026, 11, 10, 9, 0));
        s.setFechaFinalizacion(LocalDateTime.of(2026, 11, 11, 9, 0));
        s.setObservacion("=Falta el plano; ver nota");
        when(solicitudes.paraMetricas(any(), any(), any())).thenReturn(List.of(s));
        EventoSolicitud rechazo = new EventoSolicitud();
        rechazo.setSolicitudId(1L);
        rechazo.setTipoEvento("RECHAZO");
        rechazo.setActorTipo(EventoSolicitud.FUNCIONARIO);
        rechazo.setActor("Mesa Demo (mesa)");
        when(eventos.findBySolicitudIdInAndTipoEventoInOrderByFechaHoraAscIdAsc(any(), any())).thenReturn(List.of(rechazo));
    }

    @Test
    void sinElPermisoNoHayResumenNiExportacionNiRegistro() {
        doThrow(new AccessDeniedException("no")).when(politica).exigir(any(), eq(Accion.VER_DECISIONES), anyString());
        assertThrows(AccessDeniedException.class, () -> servicio.resumenPorFuncionario(auditor, DESDE, HASTA));
        assertThrows(AccessDeniedException.class, () -> servicio.exportarDecisiones(auditor, DESDE, HASTA, MetricasTramitesService.Filtro.TODOS));
        verify(solicitudes, never()).paraMetricas(any(), any(), any());
        verify(auditoria, never()).save(any());
    }

    @Test
    void laConsultaDelResumenQuedaRegistrada() {
        var r = servicio.resumenPorFuncionario(auditor, DESDE, HASTA);
        assertEquals("Mesa Demo (mesa)", r.filas().get(0).persona());
        ArgumentCaptor<AuditoriaSistema> registro = ArgumentCaptor.forClass(AuditoriaSistema.class);
        verify(auditoria).save(registro.capture());
        assertEquals("CONSULTA_DECISIONES_POR_FUNCIONARIO", registro.getValue().getAccion());
        assertSame(auditor, registro.getValue().getUsuario());
        assertTrue(registro.getValue().getDetalle().contains("2026-11-01 a 2026-11-30"));
    }

    @Test
    void laExportacionQuedaRegistradaYNoLlevaDatosDelContribuyente() {
        byte[] csv = servicio.exportarDecisiones(auditor, DESDE, HASTA,
                new MetricasTramitesService.Filtro(CalculoMetricas.NO_ADMITIDO, null, null));
        String texto = new String(csv, StandardCharsets.UTF_8);
        assertTrue(texto.startsWith("﻿Solicitud;Trámite;Fecha;Resultado;Propuso;Decidió;Motivo"));
        assertTrue(texto.contains("SOL-2026-000001;Uso de suelo;11/11/2026 09:00;No admitido;;Mesa Demo (mesa);"), texto);
        assertTrue(texto.contains("\"'=Falta el plano; ver nota\""), "lo que Excel tomaría por fórmula va como texto");
        assertFalse(texto.contains("4123456") || texto.contains("María"), "sin datos del contribuyente");

        ArgumentCaptor<AuditoriaSistema> registro = ArgumentCaptor.forClass(AuditoriaSistema.class);
        verify(auditoria).save(registro.capture());
        assertEquals("EXPORTACION_DECISIONES", registro.getValue().getAccion());
        assertTrue(registro.getValue().getDetalle().contains("resultado No admitido"));
        assertTrue(registro.getValue().getDetalle().endsWith("1 filas"));
    }
}
