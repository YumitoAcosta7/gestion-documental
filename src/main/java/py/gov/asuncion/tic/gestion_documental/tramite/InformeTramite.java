package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Lo que produce un paso: lo carga un técnico y lo aprueba o devuelve otra persona (RESPONSABLE)
@Entity
@Table(name = "informes_tramite")
@Getter
@Setter
@NoArgsConstructor
public class InformeTramite {

    public static final String PROPUESTO = "PROPUESTO";
    public static final String APROBADO = "APROBADO";
    public static final String DEVUELTO = "DEVUELTO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    @Column(name = "paso_orden", nullable = false)
    private Integer pasoOrden;

    @Enumerated(EnumType.STRING)
    @Column(name = "resultado_propuesto", nullable = false, length = 20)
    private ResultadoTramite resultadoPropuesto;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String resumen;

    @Column(name = "nombre_original", nullable = false, length = 255)
    private String nombreOriginal;

    @Column(name = "ruta_almacenamiento", nullable = false, length = 500)
    private String rutaAlmacenamiento;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(nullable = false, length = 20)
    private String estado = PROPUESTO;

    @Column(name = "cargado_por_id", nullable = false)
    private Integer cargadoPorId;

    @Column(name = "fecha_carga", nullable = false)
    private LocalDateTime fechaCarga = LocalDateTime.now();

    @Column(name = "revisado_por_id")
    private Integer revisadoPorId;

    @Column(name = "fecha_revision")
    private LocalDateTime fechaRevision;

    @Column(name = "motivo_devolucion", columnDefinition = "TEXT")
    private String motivoDevolucion;
}
