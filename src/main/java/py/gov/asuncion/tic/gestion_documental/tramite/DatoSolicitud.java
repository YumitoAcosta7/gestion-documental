package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Valor de un campo del formulario. Guarda la etiqueta vigente al presentar, por si el catálogo cambia.
@Entity
@Table(name = "datos_solicitud")
@Getter
@Setter
@NoArgsConstructor
public class DatoSolicitud {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    @Column(nullable = false, length = 40)
    private String clave;

    @Column(nullable = false, length = 150)
    private String etiqueta;

    @Column(nullable = false, length = 2000)
    private String valor;
}
