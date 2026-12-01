package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Intento de pago de la tasa por la pasarela. Una solicitud tiene a lo sumo un pago PAGADO.
@Entity
@Table(name = "pagos_solicitud")
@Getter
@Setter
@NoArgsConstructor
public class PagoSolicitud {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String PAGADO = "PAGADO";
    public static final String FALLIDO = "FALLIDO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "solicitud_id", nullable = false)
    private Long solicitudId;

    @Column(name = "monto_guaranies", nullable = false)
    private Long montoGuaranies;

    @Column(nullable = false, length = 20)
    private String estado = PENDIENTE;

    @Column(nullable = false, length = 30)
    private String proveedor;

    // Identificador del pago ante la pasarela
    @Column(nullable = false, length = 80, unique = true)
    private String referencia;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    @Column(name = "fecha_confirmacion")
    private LocalDateTime fechaConfirmacion;

    // Pago en la caja municipal registrado por un funcionario (ingreso presencial, V32)
    @Column(name = "registrado_por_id")
    private Integer registradoPorId;
}
