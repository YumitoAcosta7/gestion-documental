package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// PDF que adjuntó el contribuyente. Una corrección agrega uno nuevo y deja el anterior no vigente.
@Entity
@Table(name = "adjuntos_solicitud")
@Getter
@Setter
@NoArgsConstructor
public class AdjuntoSolicitud {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    // null = documento adicional aportado al responder una observación
    @Column(name = "requisito_id")
    private Integer requisitoId;

    @Column(name = "nombre_original", nullable = false, length = 255)
    private String nombreOriginal;

    @Column(name = "ruta_almacenamiento", nullable = false, length = 500)
    private String rutaAlmacenamiento;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "tamanio_bytes", nullable = false)
    private Long tamanioBytes;

    @Column(name = "fecha_subida", nullable = false)
    private LocalDateTime fechaSubida = LocalDateTime.now();

    @Column(nullable = false)
    private Boolean vigente = true;
}
