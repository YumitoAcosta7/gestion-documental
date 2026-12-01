package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InformeTramiteRepository extends JpaRepository<InformeTramite, Long> {

    List<InformeTramite> findBySolicitudIdOrderByFechaCargaAscIdAsc(Long solicitudId);

    Optional<InformeTramite> findBySolicitudIdAndEstado(Long solicitudId, String estado);

    Optional<InformeTramite> findByIdAndSolicitudId(Long id, Long solicitudId);

    List<InformeTramite> findBySolicitudIdIn(java.util.Collection<Long> solicitudIds);
}
