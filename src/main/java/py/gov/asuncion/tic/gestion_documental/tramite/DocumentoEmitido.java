package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Resultado entregado al contribuyente: el informe aprobado con el código de verificación estampado
@Entity
@Table(name = "documentos_emitidos")
@Getter
@Setter
@NoArgsConstructor
public class DocumentoEmitido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "solicitud_id", nullable = false)
    private SolicitudTramite solicitud;

    @Column(name = "informe_id", nullable = false)
    private Long informeId;

    @Column(name = "codigo_verificacion", nullable = false, length = 20, unique = true)
    private String codigoVerificacion;

    @Column(name = "ruta_almacenamiento", nullable = false, length = 500)
    private String rutaAlmacenamiento;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "emitido_por_id", nullable = false)
    private Integer emitidoPorId;

    @Column(name = "fecha_emision", nullable = false)
    private LocalDateTime fechaEmision = LocalDateTime.now();
}
