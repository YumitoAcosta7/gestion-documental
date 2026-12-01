package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AdjuntoSolicitudRepository extends JpaRepository<AdjuntoSolicitud, Long> {

    List<AdjuntoSolicitud> findBySolicitudIdOrderByFechaSubidaAscIdAsc(Long solicitudId);

    List<AdjuntoSolicitud> findBySolicitudIdAndRequisitoIdAndVigenteTrue(Long solicitudId, Integer requisitoId);

    Optional<AdjuntoSolicitud> findByIdAndSolicitudId(Long id, Long solicitudId);
}
