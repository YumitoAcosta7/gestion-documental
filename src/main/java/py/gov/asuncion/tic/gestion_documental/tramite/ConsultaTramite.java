package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Consulta a otra oficina durante un paso (desvío con retorno, V32): la oficina del paso pregunta, la otra
// responde y el expediente sigue donde estaba. Mientras haya una pendiente, el paso no se aprueba.
@Entity
@Table(name = "consultas_tramite")
@Getter
@Setter
@NoArgsConstructor
public class ConsultaTramite {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String RESPONDIDA = "RESPONDIDA";
    public static final String RETIRADA = "RETIRADA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    @Column(name = "paso_orden", nullable = false)
    private Integer pasoOrden;

    @Column(name = "dependencia_origen_id", nullable = false)
    private Integer dependenciaOrigenId;

    @Column(name = "dependencia_destino_id", nullable = false)
    private Integer dependenciaDestinoId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String pregunta;

    @Column(name = "solicitada_por_id", nullable = false)
    private Integer solicitadaPorId;

    @Column(name = "fecha_solicitud", nullable = false)
    private LocalDateTime fechaSolicitud = LocalDateTime.now();

    @Column(nullable = false, length = 20)
    private String estado = PENDIENTE;

    @Column(columnDefinition = "TEXT")
    private String respuesta;

    @Column(name = "respondida_por_id")
    private Integer respondidaPorId;

    @Column(name = "fecha_respuesta")
    private LocalDateTime fechaRespuesta;

    @Column(name = "nombre_original", length = 255)
    private String nombreOriginal;

    @Column(name = "ruta_almacenamiento", length = 500)
    private String rutaAlmacenamiento;

    @Column(length = 64)
    private String sha256;
}
