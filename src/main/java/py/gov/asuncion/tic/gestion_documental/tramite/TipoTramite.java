package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Catálogo de trámites (V30). Los pasos, requisitos y campos se consultan por su repositorio.
@Entity
@Table(name = "tipos_tramite")
@Getter
@Setter
@NoArgsConstructor
public class TipoTramite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 40, unique = true)
    private String codigo;

    @Column(nullable = false, length = 200)
    private String nombre;

    @Column(columnDefinition = "TEXT")
    private String descripcion;

    // Mesa virtual: dependencia que verifica los requisitos y admite la solicitud
    @Column(name = "dependencia_recepcion_id", nullable = false)
    private Integer dependenciaRecepcionId;

    @Column(name = "publicado_portal", nullable = false)
    private Boolean publicadoPortal = false;

    @Column(nullable = false)
    private Boolean activo = true;

    // Tasa fija en guaraníes; null = sin tasa
    @Column(name = "tasa_guaranies")
    private Long tasaGuaranies;

    @Column(name = "dias_admision", nullable = false)
    private Integer diasAdmision = 2;

    @Column(name = "dias_observacion", nullable = false)
    private Integer diasObservacion = 10;

    @Column(name = "referencia_geo", length = 20)
    private String referenciaGeo;

    // ── Versiones (V32): la familia agrupa las versiones de un mismo trámite ───────────
    public static final String BORRADOR = "BORRADOR";
    public static final String EN_REVISION = "EN_REVISION";
    public static final String PUBLICADO = "PUBLICADO";
    public static final String RETIRADO = "RETIRADO";

    // Código público del trámite (URL del portal); igual en todas sus versiones
    @Column(nullable = false, length = 40)
    private String familia;

    @Column(nullable = false)
    private Integer version = 1;

    @Column(nullable = false, length = 20)
    private String estado = BORRADOR;

    @Column(name = "creado_por_id")
    private Integer creadoPorId;

    @Column(name = "fecha_creacion", nullable = false)
    private java.time.LocalDateTime fechaCreacion = java.time.LocalDateTime.now();

    @Column(name = "enviado_revision_por_id")
    private Integer enviadoRevisionPorId;

    @Column(name = "fecha_envio_revision")
    private java.time.LocalDateTime fechaEnvioRevision;

    @Column(name = "publicado_por_id")
    private Integer publicadoPorId;

    @Column(name = "fecha_publicacion")
    private java.time.LocalDateTime fechaPublicacion;

    @Column(name = "motivo_devolucion", columnDefinition = "TEXT")
    private String motivoDevolucion;

    public boolean tieneTasa() {
        return tasaGuaranies != null && tasaGuaranies > 0;
    }

    public boolean editable() {
        return BORRADOR.equals(estado);
    }

    public String getEstadoDescripcion() {
        return switch (estado) {
            case BORRADOR -> "Borrador";
            case EN_REVISION -> "En revisión";
            case PUBLICADO -> "Publicado";
            case RETIRADO -> "Retirado";
            default -> estado;
        };
    }
}
