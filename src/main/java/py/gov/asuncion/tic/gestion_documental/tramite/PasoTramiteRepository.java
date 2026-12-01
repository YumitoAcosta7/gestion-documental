package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PasoTramiteRepository extends JpaRepository<PasoTramite, Integer> {

    List<PasoTramite> findByTipoTramiteIdOrderByOrdenAsc(Integer tipoTramiteId);

    Optional<PasoTramite> findByTipoTramiteIdAndOrden(Integer tipoTramiteId, Integer orden);

    List<PasoTramite> findByTipoTramiteIdIn(java.util.Collection<Integer> tipoTramiteIds);
}
