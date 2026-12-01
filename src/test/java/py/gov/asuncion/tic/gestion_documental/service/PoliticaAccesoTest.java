package py.gov.asuncion.tic.gestion_documental.service;

import org.junit.jupiter.api.Test;
import py.gov.asuncion.tic.gestion_documental.domain.Accion;
import py.gov.asuncion.tic.gestion_documental.domain.Asignacion;
import py.gov.asuncion.tic.gestion_documental.domain.RolAsignacion;
import py.gov.asuncion.tic.gestion_documental.domain.Usuario;
import py.gov.asuncion.tic.gestion_documental.repository.AsignacionRepository;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PoliticaAccesoTest {

    private final AsignacionRepository repositorio = mock(AsignacionRepository.class);
    private final PoliticaAcceso politica = new PoliticaAcceso(repositorio);

    private Usuario usuarioCon(RolAsignacion... roles) {
        Usuario u = new Usuario();
        u.setId(7);
        List<Asignacion> asignaciones = java.util.Arrays.stream(roles)
                .map(r -> Asignacion.builder().rol(r).build()).toList();
        when(repositorio.findVigentes(eq(7), any())).thenReturn(asignaciones);
        return u;
    }

    @Test
    void mesaDeEntradaHaceTodoElTramiteSinAdministrarElSistema() {
        // Tampoco ve las decisiones por funcionario (rol AUDITOR, V31) ni configura trámites (rol CONFIGURADOR, V32)
        assertEquals(EnumSet.complementOf(EnumSet.of(Accion.ADMINISTRAR_SISTEMA, Accion.VER_DECISIONES, Accion.CONFIGURAR_TRAMITES)),
                politica.acciones(usuarioCon(RolAsignacion.MESA_ENTRADA)));
    }

    @Test
    void elConfiguradorSoloConfiguraTramites() {
        // Crea y mapea trámites, pero no tramita expedientes ni ve la auditoría
        assertEquals(EnumSet.of(Accion.CONFIGURAR_TRAMITES), politica.acciones(usuarioCon(RolAsignacion.CONFIGURADOR)));
    }

    @Test
    void soloElConfiguradorConfiguraTramites() {
        for (RolAsignacion r : RolAsignacion.values()) {
            if (r != RolAsignacion.CONFIGURADOR) {
                assertFalse(politica.puede(usuarioCon(r), Accion.CONFIGURAR_TRAMITES), r.name());
            }
        }
    }

    @Test
    void elAuditorSoloVeLasDecisionesSinTramitar() {
        assertEquals(EnumSet.of(Accion.VER_DECISIONES), politica.acciones(usuarioCon(RolAsignacion.AUDITOR)));
    }

    @Test
    void ningunRolDeTramiteVeLasDecisionesPorFuncionario() {
        for (RolAsignacion r : RolAsignacion.values()) {
            if (r != RolAsignacion.AUDITOR) {
                assertFalse(politica.puede(usuarioCon(r), Accion.VER_DECISIONES), r.name());
            }
        }
    }

    @Test
    void responsableDerivaPeroNoRegistraIngresosNiSalidas() {
        Usuario u = usuarioCon(RolAsignacion.RESPONSABLE);
        assertTrue(politica.puede(u, Accion.DERIVAR));
        assertTrue(politica.puede(u, Accion.FORZAR_CIERRE));
        assertFalse(politica.puede(u, Accion.REGISTRAR_INGRESO));
        assertFalse(politica.puede(u, Accion.REGISTRAR_SALIDA));
        assertFalse(politica.puede(u, Accion.SUPERVISAR_PASES));
    }

    @Test
    void variasAsignacionesSumanAcciones() {
        Usuario u = usuarioCon(RolAsignacion.RESPONSABLE, RolAsignacion.OPERADOR);
        assertEquals(EnumSet.of(Accion.DERIVAR, Accion.REGISTRAR_ACTUACION, Accion.FORZAR_CIERRE, Accion.VER_AUDITORIA, Accion.VER_REPORTES, Accion.GESTIONAR_ARCHIVO),
                politica.acciones(u));
    }

    @Test
    void unaCuentaDeAdministracionSoloAdministra() {
        Usuario u = usuarioCon(RolAsignacion.ADMIN_SISTEMA);
        assertEquals(EnumSet.of(Accion.ADMINISTRAR_SISTEMA), politica.acciones(u));
        assertFalse(politica.trabajaEnExpedientes(u));
    }

    @Test
    void aunqueTengaOtrasAsignacionesNoTramita() {
        Usuario u = usuarioCon(RolAsignacion.MESA_ENTRADA, RolAsignacion.ADMIN_SISTEMA);
        assertEquals(EnumSet.of(Accion.ADMINISTRAR_SISTEMA), politica.acciones(u));
        assertFalse(politica.trabajaEnExpedientes(u));
    }

    @Test
    void consultaSoloLee() {
        assertTrue(politica.acciones(usuarioCon(RolAsignacion.CONSULTA)).isEmpty());
    }

    @Test
    void sinAsignacionesVigentesNoSeTrabaja() {
        // Una suplencia vencida ya no aparece entre las vigentes y deja de habilitar sola
        assertTrue(politica.acciones(usuarioCon()).isEmpty());
        assertFalse(politica.trabajaEnExpedientes(usuarioCon()));
        assertTrue(politica.trabajaEnExpedientes(usuarioCon(RolAsignacion.OPERADOR)));
    }

    @Test
    void lasAutoridadesLlevanElPrefijoDePermiso() {
        assertTrue(politica.autoridades(usuarioCon(RolAsignacion.OPERADOR)).stream()
                .anyMatch(a -> "PERMISO_REGISTRAR_ACTUACION".equals(a.getAuthority())));
    }
}
