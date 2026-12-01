package py.gov.asuncion.tic.gestion_documental.tramite;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PagoSolicitudRepository extends JpaRepository<PagoSolicitud, Long> {

    // La confirmación de la pasarela puede llegar dos veces: se bloquea la fila para procesarla una sola vez
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PagoSolicitud p WHERE p.referencia = :referencia")
    Optional<PagoSolicitud> bloquearPorReferencia(@Param("referencia") String referencia);

    Optional<PagoSolicitud> findByReferencia(String referencia);

    List<PagoSolicitud> findBySolicitudIdOrderByFechaCreacionAsc(Long solicitudId);
}
