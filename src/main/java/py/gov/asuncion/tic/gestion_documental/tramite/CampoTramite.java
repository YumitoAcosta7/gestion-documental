package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Dato que pide el formulario del trámite (cuenta catastral, dirección...)
@Entity
@Table(name = "campos_tramite")
@Getter
@Setter
@NoArgsConstructor
public class CampoTramite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "tipo_tramite_id", nullable = false)
    private Integer tipoTramiteId;

    @Column(nullable = false)
    private Integer orden;

    @Column(nullable = false, length = 40)
    private String clave;

    @Column(nullable = false, length = 150)
    private String etiqueta;

    @Column(length = 300)
    private String ayuda;

    @Column(nullable = false)
    private Boolean obligatorio = true;

    @Column(name = "largo_maximo", nullable = false)
    private Integer largoMaximo = 200;
}
