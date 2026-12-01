package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Paso del recorrido de un tipo de trámite: qué oficina lo hace, en cuántos días hábiles y qué produce
@Entity
@Table(name = "pasos_tramite")
@Getter
@Setter
@NoArgsConstructor
public class PasoTramite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "tipo_tramite_id", nullable = false)
    private Integer tipoTramiteId;

    @Column(nullable = false)
    private Integer orden;

    @Column(nullable = false, length = 200)
    private String nombre;

    @Column(name = "dependencia_id", nullable = false)
    private Integer dependenciaId;

    @Column(name = "dias_habiles", nullable = false)
    private Integer diasHabiles;

    @Column(name = "tipo_documento", nullable = false, length = 20)
    private String tipoDocumento;
}
