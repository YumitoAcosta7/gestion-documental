package py.gov.asuncion.tic.gestion_documental.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.UsuarioRepository;
import py.gov.asuncion.tic.gestion_documental.service.PoliticaAcceso;
import py.gov.asuncion.tic.gestion_documental.tramite.*;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// 🌐 Puertas del portal (docs/diseno-piloto-portal-tramites.md §3): la cadena del portal y la interna no se
// mezclan. Un contribuyente no entra al sistema interno ni un funcionario al portal; lo público es solo el
// catálogo, el ingreso y la verificación. Los servicios están simulados: se prueba la puerta de entrada.
@WebMvcTest(controllers = {PortalController.class, VerificacionController.class, TramiteInternoController.class,
        ConfiguracionTramitesController.class, AuditoriaController.class})
@Import({SecurityConfig.class, PortalSecurityConfig.class})
class PortalSeguridadTest {

    @Autowired MockMvc mvc;

    @MockitoBean PortalService portalService;
    @MockitoBean ConfiguracionPortal configuracion;
    @MockitoBean TramiteInternoService tramiteInternoService;
    @MockitoBean MetricasTramitesService metricasTramitesService;
    @MockitoBean DocumentoEmitidoRepository emitidos;
    @MockitoBean AlmacenTramites almacen;
    @MockitoBean UsuarioRepository usuarioRepository;
    @MockitoBean PoliticaAcceso politicaAcceso;
    @MockitoBean AvisosService avisosService;
    @MockitoBean RegistroIniciosSesion registroIniciosSesion;
    @MockitoBean ConfiguracionTramitesService configuracionTramitesService;
    @MockitoBean AuditoriaTramitesService auditoriaTramitesService;
    @MockitoBean py.gov.asuncion.tic.gestion_documental.service.DocumentoService documentoService;

    private static final PreAuthenticatedAuthenticationToken CIUDADANO = new PreAuthenticatedAuthenticationToken(
            new CiudadanoSesion(1L, "4123456", "María Prueba"), "N/A", List.of(new SimpleGrantedAuthority("ROLE_CIUDADANO")));

    @BeforeEach
    void preparar() {
        when(usuarioRepository.findByUsernameAndActivoTrue(any())).thenAnswer(inv -> {
            Usuario u = new Usuario();
            u.setId(7);
            u.setUsername(inv.getArgument(0));
            u.setActivo(true);
            return Optional.of(u);
        });
        when(politicaAcceso.autoridades(any())).thenReturn(List.of(new SimpleGrantedAuthority(Accion.REGISTRAR_ACTUACION.autoridad())));
        when(portalService.catalogo()).thenReturn(List.of());
        when(portalService.misSolicitudes(any())).thenReturn(List.of());
        when(tramiteInternoService.bandeja(any(), any())).thenReturn(List.of());
        when(tramiteInternoService.contadores(any())).thenReturn(java.util.Map.of());
    }

    private MvcResult hacer(org.springframework.test.web.servlet.RequestBuilder pedido) throws Exception {
        return mvc.perform(pedido).andReturn();
    }

    @Test
    void loPublicoEsSoloCatalogoIngresoYVerificacion() throws Exception {
        assertEquals(200, hacer(get("/portal")).getResponse().getStatus());
        assertEquals(200, hacer(get("/portal/ingresar")).getResponse().getStatus());
        assertEquals(200, hacer(get("/verificar")).getResponse().getStatus());
        assertEquals(200, hacer(get("/verificar/ABCD-EFGH-JK23")).getResponse().getStatus());
    }

    @Test
    void sinIngresarElPortalLlevaAlIngresoDelPortalNoAlInterno() throws Exception {
        MvcResult r = hacer(get("/portal/solicitudes"));
        assertEquals(302, r.getResponse().getStatus());
        assertTrue(r.getResponse().getRedirectedUrl().endsWith("/portal/ingresar"), r.getResponse().getRedirectedUrl());
        r = hacer(get("/portal/tramites/USO-SUELO-COMERCIAL"));
        assertTrue(r.getResponse().getRedirectedUrl().endsWith("/portal/ingresar"));
    }

    @Test
    void elContribuyenteEntraAlPortal() throws Exception {
        assertEquals(200, hacer(get("/portal/solicitudes").with(authentication(CIUDADANO))).getResponse().getStatus());
    }

    @Test
    void elContribuyenteNoEntraAlSistemaInterno() throws Exception {
        assertEquals(403, hacer(get("/tramites").with(authentication(CIUDADANO))).getResponse().getStatus());
        assertEquals(403, hacer(post("/tramites/1/aprobar").with(authentication(CIUDADANO)).with(csrf())).getResponse().getStatus());
    }

    @Test
    void unFuncionarioNoActuaComoContribuyente() throws Exception {
        assertEquals(403, hacer(get("/portal/solicitudes").with(user("tecnico"))).getResponse().getStatus());
        assertEquals(403, hacer(post("/portal/solicitudes/SOL-2026-000001/desistir").with(user("tecnico")).with(csrf()))
                .getResponse().getStatus());
    }

    @Test
    void elAuditorVeElTableroPeroNoTramita() throws Exception {
        when(politicaAcceso.autoridades(any())).thenReturn(List.of(new SimpleGrantedAuthority(Accion.VER_DECISIONES.autoridad())));
        when(metricasTramitesService.tablero(any(), any(), any(), any())).thenReturn(new MetricasTramitesService.Tablero(
                java.time.LocalDate.now(), java.time.LocalDate.now(), new CalculoMetricas.Resumen(0, 0, 0, 0, 0, 0, 0, null, null, 0),
                List.of(), List.of(), List.of(), 0, List.of(), MetricasTramitesService.Filtro.TODOS, List.of(), List.of()));
        assertEquals(200, hacer(get("/tramites/metricas").with(user("auditora"))).getResponse().getStatus());
        assertEquals(403, hacer(get("/tramites").with(user("auditora"))).getResponse().getStatus());
        assertEquals(403, hacer(post("/tramites/1/aprobar").with(user("auditora")).with(csrf())).getResponse().getStatus());
    }

    @Test
    void configurarTramitesEsSoloDelConfigurador() throws Exception {
        when(configuracionTramitesService.familias(any())).thenReturn(List.of());
        // Quien tramita no configura
        assertEquals(403, hacer(get("/tramites/configuracion").with(user("tecnico"))).getResponse().getStatus());
        assertEquals(403, hacer(post("/tramites/configuracion/1/publicar").with(user("tecnico")).with(csrf())).getResponse().getStatus());
        // El configurador configura, pero no entra a la bandeja ni a la auditoría
        when(politicaAcceso.autoridades(any())).thenReturn(List.of(new SimpleGrantedAuthority(Accion.CONFIGURAR_TRAMITES.autoridad())));
        assertEquals(200, hacer(get("/tramites/configuracion").with(user("configurador"))).getResponse().getStatus());
        assertEquals(403, hacer(get("/tramites").with(user("configurador"))).getResponse().getStatus());
        assertEquals(403, hacer(get("/auditoria/usuarios").with(user("configurador"))).getResponse().getStatus());
        // Sin token CSRF no se publica
        assertEquals(403, hacer(post("/tramites/configuracion/1/publicar").with(user("configurador"))).getResponse().getStatus());
    }

    @Test
    void laAuditoriaEsSoloDelAuditor() throws Exception {
        assertEquals(403, hacer(get("/auditoria/usuarios").with(user("tecnico"))).getResponse().getStatus());
        assertEquals(403, hacer(get("/auditoria/tramites.csv").with(user("tecnico"))).getResponse().getStatus());
        assertEquals(403, hacer(get("/auditoria/inicios").with(authentication(CIUDADANO))).getResponse().getStatus());
        when(politicaAcceso.autoridades(any())).thenReturn(List.of(new SimpleGrantedAuthority(Accion.VER_DECISIONES.autoridad())));
        when(auditoriaTramitesService.usuariosAuditables(any())).thenReturn(List.of());
        assertEquals(200, hacer(get("/auditoria/usuarios").with(user("auditora"))).getResponse().getStatus());
    }

    @Test
    void sinPermisosNoSeExportanDecisiones() throws Exception {
        when(politicaAcceso.autoridades(any())).thenReturn(List.of());
        assertEquals(403, hacer(get("/tramites/metricas/decisiones.csv").with(user("consulta"))).getResponse().getStatus());
    }

    @Test
    void laBandejaInternaExigeRegistrarActuacion() throws Exception {
        assertEquals(200, hacer(get("/tramites").with(user("tecnico"))).getResponse().getStatus());
        when(politicaAcceso.autoridades(any())).thenReturn(List.of());
        assertEquals(403, hacer(get("/tramites").with(user("consulta"))).getResponse().getStatus());
    }

    @Test
    void sinTokenCsrfNoSeAceptanEnvios() throws Exception {
        assertEquals(403, hacer(post("/portal/ingresar/simulado").param("documento", "1234567")
                .param("nombres", "A").param("apellidos", "B")).getResponse().getStatus());
        assertEquals(403, hacer(post("/portal/solicitudes/SOL-2026-000001/desistir").with(authentication(CIUDADANO)))
                .getResponse().getStatus());
    }

    @Test
    void elIngresoSimuladoNoFuncionaSiNoEstaHabilitado() throws Exception {
        when(configuracion.isIdentidadSimulada()).thenReturn(false);
        MvcResult r = hacer(post("/portal/ingresar/simulado").with(csrf()).param("documento", "1234567")
                .param("nombres", "A").param("apellidos", "B"));
        assertEquals("/portal/ingresar", r.getResponse().getRedirectedUrl());
        org.mockito.Mockito.verify(portalService, org.mockito.Mockito.never()).ingresar(any(), any(), any(), any(), any(), any());
    }

    @Test
    void laSolicitudDeOtroResponde404() throws Exception {
        when(portalService.detalle(any(), any())).thenThrow(new java.util.NoSuchElementException("Solicitud inexistente"));
        assertEquals(404, hacer(get("/portal/solicitudes/SOL-2026-000099").with(authentication(CIUDADANO))).getResponse().getStatus());
    }
}
