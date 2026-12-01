package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

// Solicitud presentada por el portal. Al admitirse recibe número de expediente (serie CUTI)
// y recorre los pasos de su tipo de trámite.
@Entity
@Table(name = "solicitudes_tramite")
@Getter
@Setter
@NoArgsConstructor
public class SolicitudTramite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20, unique = true)
    private String numero;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tipo_tramite_id", nullable = false)
    private TipoTramite tipoTramite;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ciudadano_id", nullable = false)
    private Ciudadano ciudadano;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoSolicitud estado;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ResultadoTramite resultado;

    @Column(name = "numero_expediente", length = 30, unique = true)
    private String numeroExpediente;

    @Column(name = "paso_actual")
    private Integer pasoActual;

    @Column(name = "declaracion_jurada", nullable = false)
    private Boolean declaracionJurada;

    @Column(name = "huella_presentacion", nullable = false, length = 64)
    private String huellaPresentacion;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    @Column(name = "fecha_presentacion")
    private LocalDateTime fechaPresentacion;

    @Column(name = "fecha_admision")
    private LocalDateTime fechaAdmision;

    @Column(name = "fecha_finalizacion")
    private LocalDateTime fechaFinalizacion;

    // Vencimiento del plazo en curso: de la mesa, del paso o del contribuyente si está observada
    @Column(name = "plazo_vence")
    private LocalDate plazoVence;

    // Último motivo de observación, rechazo o desistimiento
    @Column(columnDefinition = "TEXT")
    private String observacion;

    // PORTAL o PRESENCIAL (cargada en la mesa por un funcionario, V32)
    @Column(nullable = false, length = 20)
    private String origen = "PORTAL";

    @Column(name = "registrada_por_id")
    private Integer registradaPorId;

    // Dos funcionarios no pueden resolver la misma solicitud a la vez
    @Version
    @Column(nullable = false)
    private Integer version;

    public boolean vencida() {
        return estado != null && estado.esAbierta() && plazoVence != null && plazoVence.isBefore(LocalDate.now());
    }
}
