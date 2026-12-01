package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AvisoCiudadanoRepository extends JpaRepository<AvisoCiudadano, Long> {

    List<AvisoCiudadano> findByCiudadanoIdOrderByFechaCreacionDescIdDesc(Long ciudadanoId, Pageable pagina);

    long countByCiudadanoIdAndLeidoFalse(Long ciudadanoId);

    List<AvisoCiudadano> findByCorreoEstadoOrderByIdAsc(String correoEstado, Pageable pagina);

    @Modifying
    @Query("UPDATE AvisoCiudadano a SET a.leido = true WHERE a.ciudadanoId = :ciudadanoId AND a.leido = false")
    int marcarLeidos(@Param("ciudadanoId") Long ciudadanoId);
}
