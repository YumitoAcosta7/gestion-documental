package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampoTramiteRepository extends JpaRepository<CampoTramite, Integer> {

    List<CampoTramite> findByTipoTramiteIdOrderByOrdenAsc(Integer tipoTramiteId);
}
