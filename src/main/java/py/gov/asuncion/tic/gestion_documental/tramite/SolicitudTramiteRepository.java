package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SolicitudTramiteRepository extends JpaRepository<SolicitudTramite, Long> {

    Optional<SolicitudTramite> findByNumero(String numero);

    List<SolicitudTramite> findByCiudadanoIdOrderByFechaCreacionDesc(Long ciudadanoId);

    long countByCiudadanoIdAndFechaCreacionAfter(Long ciudadanoId, LocalDateTime desde);

    // 🔢 Número de solicitud SOL-AAAA-NNNNNN: misma técnica que series_cuti, la fila queda bloqueada hasta el commit
    @Query(value = """
        INSERT INTO series_solicitudes (anio, ultimo) VALUES (:anio, 1)
        ON CONFLICT (anio) DO UPDATE SET ultimo = series_solicitudes.ultimo + 1
        RETURNING ultimo
        """, nativeQuery = true)
    Integer siguienteNumero(@Param("anio") int anio);

    // 🧭 Dependencias en las que el usuario actúa con alguno de los roles, por sus asignaciones vigentes hoy
    // (con sus subordinadas si la asignación las incluye). Una cuenta de administración no actúa en trámites.
    @Query(value = """
        WITH amb AS (
            SELECT dep.ruta, a.incluye_subordinadas
              FROM asignaciones a JOIN dependencias dep ON dep.id = a.dependencia_ambito_id
             WHERE a.usuario_id = :usuarioId AND a.activa AND a.rol IN (:roles)
               AND a.vigente_desde <= CURRENT_DATE AND (a.vigente_hasta IS NULL OR a.vigente_hasta >= CURRENT_DATE)
               AND NOT EXISTS (SELECT 1 FROM asignaciones adm WHERE adm.usuario_id = :usuarioId AND adm.activa AND adm.rol = 'ADMIN_SISTEMA'
                                 AND adm.vigente_desde <= CURRENT_DATE AND (adm.vigente_hasta IS NULL OR adm.vigente_hasta >= CURRENT_DATE))
        )
        SELECT DISTINCT x.id FROM dependencias x JOIN amb ON x.ruta = amb.ruta OR (amb.incluye_subordinadas AND x.ruta LIKE amb.ruta || '%')
        """, nativeQuery = true)
    List<Integer> dependenciasConRol(@Param("usuarioId") Integer usuarioId, @Param("roles") Collection<String> roles);

    // Bandeja interna: lo que espera a la mesa virtual o al paso en curso en las dependencias dadas
    @Query("""
        SELECT s FROM SolicitudTramite s JOIN FETCH s.tipoTramite t JOIN FETCH s.ciudadano
         WHERE s.estado IN :estados
           AND (t.dependenciaRecepcionId IN :deps
                OR EXISTS (SELECT 1 FROM PasoTramite p WHERE p.tipoTramiteId = t.id AND p.orden = s.pasoActual AND p.dependenciaId IN :deps))
         ORDER BY s.plazoVence ASC NULLS LAST, s.id ASC
        """)
    List<SolicitudTramite> bandeja(@Param("deps") Collection<Integer> deps, @Param("estados") Collection<EstadoSolicitud> estados);

    // 📊 Tablero: las abiertas y las que se movieron desde la fecha, en las dependencias dadas
    @Query("""
        SELECT s FROM SolicitudTramite s JOIN FETCH s.tipoTramite t
         WHERE (t.dependenciaRecepcionId IN :deps
                OR EXISTS (SELECT 1 FROM PasoTramite p WHERE p.tipoTramiteId = t.id AND p.dependenciaId IN :deps))
           AND (s.estado IN :abiertos OR s.fechaPresentacion >= :desde OR s.fechaAdmision >= :desde
                OR s.fechaFinalizacion >= :desde)
        """)
    List<SolicitudTramite> paraMetricas(@Param("deps") Collection<Integer> deps, @Param("abiertos") Collection<EstadoSolicitud> abiertos,
                                        @Param("desde") LocalDateTime desde);

    // Estimación: las admitidas de un tipo desde una fecha, para medir cuánto tardan sus pasos de verdad
    @Query("SELECT s FROM SolicitudTramite s JOIN FETCH s.tipoTramite t WHERE t.id = :tipoId AND s.fechaAdmision >= :desde")
    List<SolicitudTramite> admitidasDesde(@Param("tipoId") Integer tipoId, @Param("desde") LocalDateTime desde);

    // Finalizadas, rechazadas o desistidas desde una fecha, para consulta
    @Query("""
        SELECT s FROM SolicitudTramite s JOIN FETCH s.tipoTramite t JOIN FETCH s.ciudadano
         WHERE s.estado IN :estados AND COALESCE(s.fechaFinalizacion, s.fechaCreacion) >= :desde
           AND (t.dependenciaRecepcionId IN :deps
                OR EXISTS (SELECT 1 FROM PasoTramite p WHERE p.tipoTramiteId = t.id AND p.dependenciaId IN :deps))
         ORDER BY COALESCE(s.fechaFinalizacion, s.fechaCreacion) DESC
        """)
    List<SolicitudTramite> cerradas(@Param("deps") Collection<Integer> deps, @Param("estados") Collection<EstadoSolicitud> estados,
                                    @Param("desde") LocalDateTime desde);
}
