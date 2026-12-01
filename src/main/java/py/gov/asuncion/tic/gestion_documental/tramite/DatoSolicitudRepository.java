package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DatoSolicitudRepository extends JpaRepository<DatoSolicitud, Long> {

    List<DatoSolicitud> findBySolicitudIdOrderByIdAsc(Long solicitudId);
}
