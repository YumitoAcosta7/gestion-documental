package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TipoTramiteRepository extends JpaRepository<TipoTramite, Integer> {

    Optional<TipoTramite> findByCodigo(String codigo);

    List<TipoTramite> findByPublicadoPortalTrueAndActivoTrueOrderByNombreAsc();

    // La versión publicada de un trámite (la que usa el portal)
    Optional<TipoTramite> findByFamiliaAndEstado(String familia, String estado);

    List<TipoTramite> findByFamiliaOrderByVersionDesc(String familia);

    List<TipoTramite> findAllByOrderByFamiliaAscVersionDesc();

    boolean existsByFamilia(String familia);

    @Query("SELECT COALESCE(MAX(t.version), 0) FROM TipoTramite t WHERE t.familia = :familia")
    int ultimaVersion(@Param("familia") String familia);

    @Query("SELECT COUNT(s) FROM SolicitudTramite s WHERE s.tipoTramite.id = :tipoId")
    long solicitudesDe(@Param("tipoId") Integer tipoId);

    @Query("SELECT COUNT(s) FROM SolicitudTramite s WHERE s.tipoTramite.familia = :familia AND s.estado IN :estados")
    long abiertasDeFamilia(@Param("familia") String familia, @Param("estados") java.util.Collection<EstadoSolicitud> estados);
}
