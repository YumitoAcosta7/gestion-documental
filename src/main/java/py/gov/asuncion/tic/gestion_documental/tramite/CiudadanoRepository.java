package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CiudadanoRepository extends JpaRepository<Ciudadano, Long> {

    Optional<Ciudadano> findByDocumentoIdentidad(String documentoIdentidad);
}
