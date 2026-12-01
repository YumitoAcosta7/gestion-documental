package py.gov.asuncion.tic.gestion_documental.tramite;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

// Solo en el perfil "demo": genera el PDF de ejemplo al que apuntan los informes de la historia inventada
// (demo/datos-demo.sql), para que ningún enlace de la demostración quede roto.
@Component
@Profile("demo")
public class PreparacionDemo implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PreparacionDemo.class);
    static final String INFORME_EJEMPLO = "informe-ejemplo-demo.pdf";

    @Value("${app.tramites.dir}")
    private String carpeta;

    @Override
    public void run(ApplicationArguments args) throws IOException {
        Path destino = Paths.get(carpeta).resolve(INFORME_EJEMPLO);
        Files.createDirectories(destino.getParent());
        if (Files.exists(destino)) {
            return;
        }
        try (PDDocument doc = new PDDocument()) {
            PDPage pagina = new PDPage(PDRectangle.A4);
            doc.addPage(pagina);
            PDType1Font negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                linea(cs, negrita, 15, 760, "Municipalidad de Asunción");
                linea(cs, negrita, 13, 735, "INFORME TÉCNICO (EJEMPLO DE DEMOSTRACIÓN)");
                linea(cs, normal, 11, 700, "Este documento ilustra el informe que carga la oficina en cada paso del trámite.");
                linea(cs, normal, 11, 682, "En la herramienta real es el informe firmado por el técnico, en PDF.");
                linea(cs, normal, 11, 646, "Datos inventados: no tiene validez.");
            }
            doc.save(destino.toFile());
        }
        log.info("Demostración: PDF de ejemplo generado en {}", destino);
    }

    private static void linea(PDPageContentStream cs, PDType1Font fuente, float tamanio, float y, String texto) throws IOException {
        cs.beginText();
        cs.setFont(fuente, tamanio);
        cs.newLineAtOffset(72, y);
        cs.showText(texto);
        cs.endText();
    }
}
