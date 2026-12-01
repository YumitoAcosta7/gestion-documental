package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface InicioSesionRepository extends JpaRepository<InicioSesion, Long> {

    // cuenta vacía = todas; exito null = ambos
    @Query("""
        SELECT i FROM InicioSesion i
         WHERE i.fechaHora >= :desde AND i.fechaHora < :hasta
           AND (:cuenta = '' OR LOWER(i.cuenta) LIKE LOWER(CONCAT('%', :cuenta, '%')))
           AND (:exito IS NULL OR i.exito = :exito)
         ORDER BY i.fechaHora DESC, i.id DESC
        """)
    List<InicioSesion> buscar(@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta,
                              @Param("cuenta") String cuenta, @Param("exito") Boolean exito, Pageable pagina);

    List<InicioSesion> findByUsuarioIdAndFechaHoraBetweenOrderByFechaHoraDesc(Integer usuarioId, LocalDateTime desde, LocalDateTime hasta);
}
