package py.gov.asuncion.tic.gestion_documental.tramite;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import py.gov.asuncion.tic.gestion_documental.service.ArchivoService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

// 📎 PDF de los trámites: adjuntos del contribuyente, informes y documentos emitidos.
// Carpeta propia (app.tramites.dir), que debe entrar en los respaldos igual que app.upload.dir.
// Mismas reglas que ArchivoService: se valida el contenido, nunca se sobrescribe, se guarda la huella
// SHA-256 y, si la transacción falla, el archivo se borra.
@Service
public class AlmacenTramites {

    private static final Logger log = LoggerFactory.getLogger(AlmacenTramites.class);

    public record Guardado(String nombre, String sha256, long tamanio) {}

    private final ArchivoService archivoService;

    @Value("${app.tramites.dir:C:/gestion-documental-uploads/tramites}")
    private String carpeta;

    public AlmacenTramites(ArchivoService archivoService) {
        this.archivoService = archivoService;
    }

    public Guardado guardarPdf(MultipartFile archivo, String prefijo) {
        archivoService.validarPdf(archivo);
        try {
            return guardar(archivo.getBytes(), prefijo);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el archivo adjunto: " + e.getMessage());
        }
    }

    public Guardado guardarBytes(byte[] contenido, String prefijo) {
        return guardar(contenido, prefijo);
    }

    public byte[] leer(String nombre) {
        Path ruta = resolver(nombre);
        if (ruta == null) {
            throw new IllegalStateException("El archivo no está en el servidor. Avise a la Dirección de TIC.");
        }
        try {
            return Files.readAllBytes(ruta);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el archivo: " + e.getMessage(), e);
        }
    }

    // Solo el nombre del archivo, dentro de la carpeta: una ruta manipulada no sale de ella
    public Path resolver(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return null;
        }
        Path candidato = Paths.get(carpeta).resolve(ArchivoService.nombreDeArchivo(nombre));
        return Files.isRegularFile(candidato) ? candidato : null;
    }

    public static String sha256(byte[] contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenido));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Guardado guardar(byte[] contenido, String prefijo) {
        Path destino = null;
        try {
            Path dir = Paths.get(carpeta);
            Files.createDirectories(dir);
            String nombre = prefijo.replaceAll("[^A-Za-z0-9-]", "_") + "_" + System.currentTimeMillis()
                    + "_" + UUID.randomUUID().toString().substring(0, 8) + ".pdf";
            destino = dir.resolve(nombre);
            Files.write(destino, contenido, java.nio.file.StandardOpenOption.CREATE_NEW);
            borrarSiLaTransaccionFalla(destino);
            return new Guardado(nombre, sha256(contenido), contenido.length);
        } catch (IOException e) {
            borrar(destino);
            throw new IllegalStateException("Error al guardar el archivo PDF: " + e.getMessage(), e);
        }
    }

    private void borrarSiLaTransaccionFalla(Path archivo) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    borrar(archivo);
                    log.info("Archivo de trámite eliminado tras rollback: {}", archivo.getFileName());
                }
            }
        });
    }

    private void borrar(Path archivo) {
        if (archivo == null) {
            return;
        }
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException e) {
            log.warn("No se pudo eliminar el archivo {}: {}", archivo, e.getMessage());
        }
    }
}
