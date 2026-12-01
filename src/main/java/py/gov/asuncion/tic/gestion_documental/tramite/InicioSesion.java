package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Inicio de sesión, exitoso o fallido, del sistema interno o del portal (V32, inmutable por trigger)
@Entity
@Table(name = "inicios_sesion")
@Getter
@Setter
@NoArgsConstructor
public class InicioSesion {

    public static final String INTERNO = "INTERNO";
    public static final String PORTAL = "PORTAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fecha_hora", nullable = false, updatable = false)
    private LocalDateTime fechaHora = LocalDateTime.now();

    @Column(nullable = false, length = 20, updatable = false)
    private String tipo;

    // Usuario interno o "C.I. <cédula>" del portal; lo que se escribió, aunque no exista
    @Column(nullable = false, length = 150, updatable = false)
    private String cuenta;

    @Column(name = "usuario_id", updatable = false)
    private Integer usuarioId;

    @Column(nullable = false, updatable = false)
    private Boolean exito;

    @Column(length = 100, updatable = false)
    private String motivo;

    @Column(name = "direccion_ip", length = 45, updatable = false)
    private String direccionIp;

    @Column(length = 300, updatable = false)
    private String navegador;
}
