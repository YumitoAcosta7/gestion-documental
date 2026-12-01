package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Documento que el contribuyente adjunta en PDF al presentar la solicitud
@Entity
@Table(name = "requisitos_tramite")
@Getter
@Setter
@NoArgsConstructor
public class RequisitoTramite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "tipo_tramite_id", nullable = false)
    private Integer tipoTramiteId;

    @Column(nullable = false)
    private Integer orden;

    @Column(nullable = false, length = 300)
    private String descripcion;

    @Column(nullable = false)
    private Boolean obligatorio = true;
}
