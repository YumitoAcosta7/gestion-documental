package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TipoTramiteRepository extends JpaRepository<TipoTramite, Integer> {

    Optional<TipoTramite> findByCodigo(String codigo);

    List<TipoTramite> findByPublicadoPortalTrueAndActivoTrueOrderByNombreAsc();
}
