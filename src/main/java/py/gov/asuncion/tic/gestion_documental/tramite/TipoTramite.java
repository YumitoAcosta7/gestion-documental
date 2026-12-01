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

    public boolean tieneTasa() {
        return tasaGuaranies != null && tasaGuaranies > 0;
    }
}
