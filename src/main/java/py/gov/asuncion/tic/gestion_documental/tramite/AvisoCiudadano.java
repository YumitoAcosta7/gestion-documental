package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Aviso al contribuyente sobre su trámite (V32): siempre en el portal y, si dejó un correo, también por correo
@Entity
@Table(name = "avisos_ciudadano")
@Getter
@Setter
@NoArgsConstructor
public class AvisoCiudadano {

    public static final String SIN_CORREO = "SIN_CORREO";
    public static final String PENDIENTE = "PENDIENTE";
    public static final String ENVIADO = "ENVIADO";
    public static final String FALLIDO = "FALLIDO";
    public static final String SIMULADO = "SIMULADO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ciudadano_id", nullable = false)
    private Long ciudadanoId;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    @Column(nullable = false, length = 200)
    private String asunto;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String cuerpo;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    @Column(nullable = false)
    private Boolean leido = false;

    @Column(name = "correo_destino", length = 150)
    private String correoDestino;

    @Column(name = "correo_estado", nullable = false, length = 20)
    private String correoEstado = SIN_CORREO;

    @Column(name = "correo_intentos", nullable = false)
    private Integer correoIntentos = 0;

    @Column(name = "correo_fecha")
    private LocalDateTime correoFecha;

    @Column(name = "correo_error", length = 300)
    private String correoError;
}
