package py.gov.asuncion.tic.gestion_documental.tramite;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;

// 🔏 Marca de emisión en cada página del documento aprobado: número de expediente, código de verificación,
// dirección para verificarlo y un código QR que lleva a esa dirección. Se dibuja sobre el contenido
// existente (modo APPEND), sin modificar el resto del PDF.
public final class EstampadoPdf {

    private static final float MARGEN = 18f;
    private static final float LADO_QR = 58f;
    private static final float ALTO_FRANJA = LADO_QR + 8f;

    private EstampadoPdf() {
    }

    public record Marca(String numeroExpediente, String codigo, String urlVerificacion, String emisor, String fecha) {}

    public static byte[] estampar(byte[] pdf, Marca marca) {
        try (PDDocument documento = Loader.loadPDF(pdf)) {
            if (documento.isEncrypted()) {
                throw new IllegalArgumentException("El PDF está protegido con contraseña y no se puede emitir.");
            }
            BitMatrix qr = matrizQr(marca.urlVerificacion());
            PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font negrita = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            int total = documento.getNumberOfPages();
            int numero = 0;
            for (PDPage pagina : documento.getPages()) {
                numero++;
                PDRectangle caja = pagina.getCropBox();
                try (PDPageContentStream cs = new PDPageContentStream(documento, pagina,
                        PDPageContentStream.AppendMode.APPEND, true, true)) {
                    float x0 = caja.getLowerLeftX() + MARGEN;
                    float y0 = caja.getLowerLeftY() + MARGEN;
                    float ancho = caja.getWidth() - 2 * MARGEN;

                    // Franja blanca con borde, para que se lea sobre cualquier fondo
                    cs.setNonStrokingColor(1f, 1f, 1f);
                    cs.addRect(x0, y0, ancho, ALTO_FRANJA);
                    cs.fill();
                    cs.setStrokingColor(0.06f, 0.30f, 0.29f);
                    cs.setLineWidth(0.8f);
                    cs.addRect(x0, y0, ancho, ALTO_FRANJA);
                    cs.stroke();

                    dibujarQr(cs, qr, x0 + 4, y0 + 4, LADO_QR);

                    float tx = x0 + LADO_QR + 12;
                    float ty = y0 + ALTO_FRANJA - 14;
                    cs.setNonStrokingColor(0.13f, 0.15f, 0.17f);
                    texto(cs, negrita, 8.5f, tx, ty, "Municipalidad de Asunción · Documento emitido por el portal de trámites");
                    texto(cs, normal, 8f, tx, ty - 11, "Expediente " + marca.numeroExpediente() + " · Emitido el " + marca.fecha() + " por " + marca.emisor());
                    texto(cs, negrita, 8f, tx, ty - 22, "Código de verificación: " + marca.codigo());
                    texto(cs, normal, 7.5f, tx, ty - 33, "Verifique su autenticidad en " + marca.urlVerificacion());
                    texto(cs, normal, 7f, tx, ty - 44, "Página " + numero + " de " + total);
                }
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            documento.save(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo preparar el documento para emitirlo: " + e.getMessage(), e);
        }
    }

    static BitMatrix matrizQr(String contenido) {
        try {
            return new QRCodeWriter().encode(contenido, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 0));
        } catch (WriterException e) {
            throw new IllegalStateException("No se pudo generar el código QR", e);
        }
    }

    // Cada módulo del QR es un cuadrado negro: sin imágenes intermedias
    private static void dibujarQr(PDPageContentStream cs, BitMatrix qr, float x, float y, float lado) throws IOException {
        int n = qr.getWidth();
        float modulo = lado / n;
        cs.setNonStrokingColor(0f, 0f, 0f);
        for (int fila = 0; fila < n; fila++) {
            for (int col = 0; col < n; col++) {
                if (qr.get(col, fila)) {
                    cs.addRect(x + col * modulo, y + (n - 1 - fila) * modulo, modulo, modulo);
                }
            }
        }
        cs.fill();
    }

    // Helvetica estándar (WinAnsi): cubre los acentos y la ñ. Lo que no pueda escribir se reemplaza por "?"
    private static void texto(PDPageContentStream cs, PDType1Font fuente, float tamanio, float x, float y, String texto) throws IOException {
        StringBuilder seguro = new StringBuilder();
        for (char c : texto.toCharArray()) {
            try {
                fuente.encode(String.valueOf(c));
                seguro.append(c);
            } catch (IllegalArgumentException | IOException e) {
                seguro.append('?');
            }
        }
        cs.beginText();
        cs.setFont(fuente, tamanio);
        cs.newLineAtOffset(x, y);
        cs.showText(seguro.toString());
        cs.endText();
    }
}
