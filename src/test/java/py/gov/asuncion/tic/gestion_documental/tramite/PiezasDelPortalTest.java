package py.gov.asuncion.tic.gestion_documental.tramite;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

// Piezas sin base de datos del portal de trámites: plazos, código de verificación y estampado del PDF
class PiezasDelPortalTest {

    // ── Plazos en días hábiles ──────────────────────────────────────────────────────

    @Test
    void plazoSaltaFinesDeSemanaYFeriados() {
        LocalDate viernes = LocalDate.of(2026, 12, 4);
        assertEquals(LocalDate.of(2026, 12, 7), PlazosHabiles.sumarDiasHabiles(viernes, 1, Set.of()), "viernes + 1 = lunes");
        assertEquals(LocalDate.of(2026, 12, 8), PlazosHabiles.sumarDiasHabiles(viernes, 1, Set.of(LocalDate.of(2026, 12, 7))),
                "con el lunes feriado vence el martes");
        assertEquals(LocalDate.of(2026, 12, 18), PlazosHabiles.sumarDiasHabiles(viernes, 10, Set.of()));
        assertEquals(viernes, PlazosHabiles.sumarDiasHabiles(viernes, 0, Set.of()));
    }

    @Test
    void plazoNegativoSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> PlazosHabiles.sumarDiasHabiles(LocalDate.now(), -1, Set.of()));
    }

    // ── Código de verificación ──────────────────────────────────────────────────────

    @Test
    void codigoTieneFormaFijaYNoSeRepite() {
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String c = CodigoVerificacion.nuevo();
            assertTrue(c.matches("[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}"), c);
            assertTrue(vistos.add(c), "código repetido: " + c);
        }
    }

    @Test
    void normalizarAceptaLoQueTipeaUnaPersona() {
        assertEquals("ABCD-EFGH-JK23", CodigoVerificacion.normalizar(" abcd efgh jk23 "));
        assertEquals("ABCD-EFGH-JK23", CodigoVerificacion.normalizar("ABCDEFGHJK23"));
        assertNull(CodigoVerificacion.normalizar("ABCD-EFGH-JK2"), "corto");
        assertNull(CodigoVerificacion.normalizar("ABCD-EFGH-JK20"), "el 0 no está en el alfabeto");
        assertNull(CodigoVerificacion.normalizar("../../etc/passwd"));
        assertNull(CodigoVerificacion.normalizar(null));
    }

    // ── Datos del formulario ────────────────────────────────────────────────────────

    @Test
    void limpiarQuitaCaracteresDeControlPeroNoLosSaltos() {
        assertEquals("Calle 1\nBarrio", PortalService.limpiar("  Calle\u0000 1\nBarrio\u0007  "));
        assertEquals("", PortalService.limpiar(null));
    }

    @Test
    void cedulaSoloNumerosYLargoRazonable() {
        assertEquals("1234567", PortalService.normalizarDocumento("1.234.567"));
        assertThrows(IllegalArgumentException.class, () -> PortalService.normalizarDocumento("12"));
        assertThrows(IllegalArgumentException.class, () -> PortalService.normalizarDocumento("abc"));
        assertThrows(IllegalArgumentException.class, () -> PortalService.normalizarDocumento("1234567890123"));
    }

    // ── Corrección de datos al responder una observación ───────────────────────────

    private static CampoTramite campo(String clave, boolean obligatorio, int largo) {
        CampoTramite c = new CampoTramite();
        c.setClave(clave);
        c.setEtiqueta("Etiqueta " + clave);
        c.setObligatorio(obligatorio);
        c.setLargoMaximo(largo);
        return c;
    }

    private static final java.util.List<CampoTramite> CAMPOS = java.util.List.of(
            campo("cuenta", true, 30), campo("direccion", true, 200), campo("superficie", false, 10));

    @Test
    void soloCuentaLoQueCambio() {
        var cambios = PortalService.cambiosDeDatos(CAMPOS,
                java.util.Map.of("cuenta", "12-0456-07", "direccion", "Palma 123"),
                java.util.Map.of("cuenta", " 12-0456-08 ", "direccion", "Palma 123"));
        assertEquals(1, cambios.size());
        assertEquals("cuenta", cambios.get(0).campo().getClave());
        assertEquals("12-0456-07", cambios.get(0).anterior());
        assertEquals("12-0456-08", cambios.get(0).nuevo(), "se recortan los espacios");
    }

    @Test
    void unCampoQueNoSeEnviaNoCambia() {
        assertTrue(PortalService.cambiosDeDatos(CAMPOS, java.util.Map.of("cuenta", "1"), java.util.Map.of()).isEmpty());
    }

    @Test
    void unOpcionalSePuedeAgregarOVaciar() {
        var agregado = PortalService.cambiosDeDatos(CAMPOS, java.util.Map.of(), java.util.Map.of("superficie", "45"));
        assertEquals("", agregado.get(0).anterior());
        assertEquals("45", agregado.get(0).nuevo());
        var vaciado = PortalService.cambiosDeDatos(CAMPOS, java.util.Map.of("superficie", "45"), java.util.Map.of("superficie", " "));
        assertEquals("", vaciado.get(0).nuevo());
    }

    @Test
    void unObligatorioNoSeVaciaNiExcedeElLargo() {
        assertThrows(IllegalArgumentException.class, () -> PortalService.cambiosDeDatos(CAMPOS,
                java.util.Map.of("cuenta", "1"), java.util.Map.of("cuenta", "")));
        assertThrows(IllegalArgumentException.class, () -> PortalService.cambiosDeDatos(CAMPOS,
                java.util.Map.of("cuenta", "1"), java.util.Map.of("cuenta", "x".repeat(31))));
    }

    @Test
    void guaraniesConSeparadorDeMiles() {
        assertEquals("25.000 Gs.", PortalService.guaranies(25000L));
        assertEquals("1.250.000 Gs.", PortalService.guaranies(1250000L));
    }

    // ── Estampado del documento emitido ─────────────────────────────────────────────

    @Test
    void estampaCadaPaginaConCodigoYDireccionSinPerderPaginas() throws Exception {
        byte[] original = pdfDePrueba(3);
        byte[] estampado = EstampadoPdf.estampar(original, new EstampadoPdf.Marca("DPU-2026-000001", "ABCD-EFGH-JK23",
                "https://tramites.asuncion.gov.py/verificar/ABCD-EFGH-JK23", "DPU-D03-U01 · Unidad de Ordenamiento Urbano", "30/11/2026 17:00"));
        try (PDDocument doc = Loader.loadPDF(estampado)) {
            assertEquals(3, doc.getNumberOfPages());
            PDFTextStripper lector = new PDFTextStripper();
            for (int p = 1; p <= 3; p++) {
                lector.setStartPage(p);
                lector.setEndPage(p);
                String texto = lector.getText(doc);
                assertTrue(texto.contains("ABCD-EFGH-JK23"), "página " + p + " sin código");
                assertTrue(texto.contains("DPU-2026-000001"), "página " + p + " sin expediente");
                assertTrue(texto.contains("Página " + p + " de 3"));
                assertTrue(texto.contains("Contenido original " + p), "se perdió el contenido de la página " + p);
            }
        }
        assertNotEquals(AlmacenTramites.sha256(original), AlmacenTramites.sha256(estampado));
    }

    @Test
    void textoFueraDeLaFuenteNoRompeElEstampado() throws Exception {
        byte[] estampado = EstampadoPdf.estampar(pdfDePrueba(1), new EstampadoPdf.Marca("DPU-2026-000002", "ABCD-EFGH-JK23",
                "http://localhost/verificar/ABCD-EFGH-JK23", "Oficina ✓ 漢字", "30/11/2026 17:00"));
        try (PDDocument doc = Loader.loadPDF(estampado)) {
            assertTrue(new PDFTextStripper().getText(doc).contains("Oficina ? ??"));
        }
    }

    @Test
    void qrCodificaLaDireccionDeVerificacion() {
        var matriz = EstampadoPdf.matrizQr("https://tramites.asuncion.gov.py/verificar/ABCD-EFGH-JK23");
        assertTrue(matriz.getWidth() >= 21, "un QR tiene al menos 21 módulos por lado");
        assertEquals(matriz.getWidth(), matriz.getHeight());
    }

    @Test
    void unPdfInvalidoSeRechazaConMensaje() {
        var e = assertThrows(IllegalArgumentException.class, () -> EstampadoPdf.estampar("no es un pdf".getBytes(),
                new EstampadoPdf.Marca("X", "ABCD-EFGH-JK23", "u", "o", "f")));
        assertTrue(e.getMessage().startsWith("No se pudo preparar el documento"));
    }

    private static byte[] pdfDePrueba(int paginas) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            var fuente = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
            for (int i = 1; i <= paginas; i++) {
                PDPage pagina = new PDPage(PDRectangle.A4);
                doc.addPage(pagina);
                try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, pagina)) {
                    cs.beginText();
                    cs.setFont(fuente, 12);
                    cs.newLineAtOffset(72, 700);
                    cs.showText("Contenido original " + i);
                    cs.endText();
                }
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            doc.save(salida);
            return salida.toByteArray();
        }
    }
}
