package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RequisitoTramiteRepository extends JpaRepository<RequisitoTramite, Integer> {

    List<RequisitoTramite> findByTipoTramiteIdOrderByOrdenAsc(Integer tipoTramiteId);
}
