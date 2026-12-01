package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Persona identificada en el portal (identidad electrónica del MITIC o, en pruebas, simulada)
@Entity
@Table(name = "ciudadanos")
@Getter
@Setter
@NoArgsConstructor
public class Ciudadano {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "documento_identidad", nullable = false, length = 20, unique = true)
    private String documentoIdentidad;

    @Column(nullable = false, length = 150)
    private String nombres;

    @Column(nullable = false, length = 150)
    private String apellidos;

    @Column(length = 150)
    private String correo;

    @Column(length = 40)
    private String telefono;

    @Column(name = "proveedor_identidad", nullable = false, length = 20)
    private String proveedorIdentidad;

    @Column(name = "nivel_verificacion", length = 40)
    private String nivelVerificacion;

    @Column(name = "fecha_alta", nullable = false)
    private LocalDateTime fechaAlta = LocalDateTime.now();

    @Column(name = "ultimo_ingreso")
    private LocalDateTime ultimoIngreso;

    public String getNombreCompleto() {
        return nombres + " " + apellidos;
    }
}
