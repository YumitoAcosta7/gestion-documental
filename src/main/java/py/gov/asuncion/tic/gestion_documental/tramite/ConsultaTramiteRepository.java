package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ConsultaTramiteRepository extends JpaRepository<ConsultaTramite, Long> {

    List<ConsultaTramite> findBySolicitudIdOrderByFechaSolicitudAscIdAsc(Long solicitudId);

    List<ConsultaTramite> findByDependenciaDestinoIdInAndEstadoOrderByFechaSolicitudAsc(Collection<Integer> deps, String estado);

    boolean existsBySolicitudIdAndEstado(Long solicitudId, String estado);

    boolean existsBySolicitudIdAndDependenciaDestinoIdIn(Long solicitudId, Collection<Integer> deps);

    Optional<ConsultaTramite> findByIdAndSolicitudId(Long id, Long solicitudId);

    long countByDependenciaDestinoIdInAndEstado(Collection<Integer> deps, String estado);
}
