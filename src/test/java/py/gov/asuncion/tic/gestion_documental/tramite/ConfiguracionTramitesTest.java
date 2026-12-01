package py.gov.asuncion.tic.gestion_documental.tramite;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

// 🧩 Reglas del editor de trámites (ConfiguracionTramitesService): qué impide publicar, cómo se arman
// los códigos y las claves de los datos, y el reordenamiento de pasos sin chocar con el índice único.
class ConfiguracionTramitesTest {

    private static TipoTramite completo() {
        TipoTramite t = new TipoTramite();
        t.setNombre("Cierre de patente");
        t.setDescripcion("Baja de la patente comercial");
        t.setDependenciaRecepcionId(10);
        return t;
    }

    private static PasoTramite paso(int orden) {
        PasoTramite p = new PasoTramite();
        p.setId(orden * 100);
        p.setOrden(orden);
        return p;
    }

    private static RequisitoTramite requisito(boolean obligatorio) {
        RequisitoTramite r = new RequisitoTramite();
        r.setObligatorio(obligatorio);
        return r;
    }

    @Test
    void unTramiteCompletoNoTieneProblemas() {
        assertTrue(ConfiguracionTramitesService.problemas(completo(), List.of(paso(1)), List.of(requisito(true)), List.of()).isEmpty());
    }

    @Test
    void sinPasosNiOficinaNiNadaQuePedirNoSePublica() {
        TipoTramite t = completo();
        t.setDependenciaRecepcionId(null);
        t.setDescripcion(" ");
        List<String> p = ConfiguracionTramitesService.problemas(t, List.of(), List.of(requisito(false)), List.of());
        assertEquals(4, p.size(), p.toString());
        assertTrue(p.stream().anyMatch(x -> x.contains("pasos")));
        assertTrue(p.stream().anyMatch(x -> x.contains("oficina")));
        assertTrue(p.stream().anyMatch(x -> x.contains("descripción")));
        assertTrue(p.stream().anyMatch(x -> x.contains("no pide nada")));
    }

    @Test
    void elCodigoSeNormaliza() {
        assertEquals("CIERRE-DE-PATENTE", ConfiguracionTramitesService.normalizarCodigo(" cierre de  patente "));
        assertEquals("HABILITACION-OBRA", ConfiguracionTramitesService.normalizarCodigo("Habilitación/obra"));
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionTramitesService.normalizarCodigo("ab"));
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionTramitesService.normalizarCodigo(null));
        assertEquals("CIERRE-PATENTE-V3", ConfiguracionTramitesService.codigoVersion("CIERRE-PATENTE", 3));
    }

    @Test
    void laClaveDelDatoSaleDeLaPreguntaYNoSeRepite() {
        assertEquals("cuenta_catastral", ConfiguracionTramitesService.claveUnica("Cuenta catastral", Set.of()));
        assertEquals("cuenta_catastral_2", ConfiguracionTramitesService.claveUnica("¿Cuenta catastral?", Set.of("cuenta_catastral")));
        assertEquals("dato_2024", ConfiguracionTramitesService.claveUnica("2024", Set.of()));
        assertEquals("direccion_del_local", ConfiguracionTramitesService.claveUnica("Dirección del local", Set.of()));
        assertTrue(ConfiguracionTramitesService.claveUnica("x".repeat(80), Set.of()).length() <= 34);
    }

    @Test
    void moverIntercambiaConElVecinoPasandoPorUnOrdenTemporal() {
        List<PasoTramite> pasos = new ArrayList<>(List.of(paso(1), paso(2), paso(3)));
        List<Integer> guardados = new ArrayList<>();
        ConfiguracionTramitesService.mover(pasos, p -> p.getId() == 300, true, PasoTramite::getOrden, PasoTramite::setOrden,
                p -> guardados.add(p.getOrden()));
        assertEquals(2, pasos.get(2).getOrden());
        assertEquals(3, pasos.get(1).getOrden());
        assertEquals(List.of(9999, 3, 2), guardados);
        // El primero no sube: no hace nada
        guardados.clear();
        ConfiguracionTramitesService.mover(pasos, p -> p.getId() == 100, true, PasoTramite::getOrden, PasoTramite::setOrden,
                p -> guardados.add(p.getOrden()));
        assertTrue(guardados.isEmpty());
    }

    @Test
    void alQuitarUnPasoSeRenumera() {
        List<PasoTramite> pasos = new ArrayList<>(List.of(paso(1), paso(3), paso(4)));
        ConfiguracionTramitesService.renumerar(pasos, PasoTramite::getOrden, PasoTramite::setOrden, p -> { });
        assertEquals(List.of(1, 2, 3), pasos.stream().map(PasoTramite::getOrden).toList());
    }
}
