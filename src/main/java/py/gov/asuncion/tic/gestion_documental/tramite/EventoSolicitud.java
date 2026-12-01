package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Bitácora de la solicitud: inmutable por trigger (V30). El contribuyente ve solo los visibles.
@Entity
@Table(name = "eventos_solicitud")
@Getter
@Setter
@NoArgsConstructor
public class EventoSolicitud {

    public static final String CIUDADANO = "CIUDADANO";
    public static final String FUNCIONARIO = "FUNCIONARIO";
    public static final String SISTEMA = "SISTEMA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false, updatable = false)
    private Long solicitudId;

    @Column(name = "tipo_evento", nullable = false, length = 40, updatable = false)
    private String tipoEvento;

    @Column(name = "estado_anterior", length = 20, updatable = false)
    private String estadoAnterior;

    @Column(name = "estado_nuevo", length = 20, updatable = false)
    private String estadoNuevo;

    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String detalle;

    @Column(name = "visible_ciudadano", nullable = false, updatable = false)
    private Boolean visibleCiudadano;

    @Column(name = "actor_tipo", nullable = false, length = 20, updatable = false)
    private String actorTipo;

    @Column(nullable = false, length = 200, updatable = false)
    private String actor;

    @Column(length = 200, updatable = false)
    private String dependencia;

    @Column(name = "direccion_ip", length = 45, updatable = false)
    private String direccionIp;

    @Column(name = "fecha_hora", nullable = false, updatable = false)
    private LocalDateTime fechaHora = LocalDateTime.now();
}
