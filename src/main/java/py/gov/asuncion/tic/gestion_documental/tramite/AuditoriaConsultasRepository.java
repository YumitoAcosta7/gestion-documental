package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaDocumento;
import py.gov.asuncion.tic.gestion_documental.domain.AuditoriaSistema;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

// 🔎 Consultas de solo lectura para la auditoría (AuditoriaController): bitácoras de trámites, de expedientes,
// de administración e inicios de sesión. Ninguna modifica nada.
public interface AuditoriaConsultasRepository extends Repository<EventoSolicitud, Long> {

    // Eventos de trámites cuyo tipo recibe o recorre alguna de las dependencias dadas.
    // texto: número de solicitud o expediente, actor o detalle (vacío = todos). tipo vacío = todos.
    @Query("""
        SELECT e, s FROM EventoSolicitud e, SolicitudTramite s JOIN s.tipoTramite t
         WHERE s.id = e.solicitudId
           AND e.fechaHora >= :desde AND e.fechaHora < :hasta
           AND (t.dependenciaRecepcionId IN :deps
                OR EXISTS (SELECT 1 FROM PasoTramite p WHERE p.tipoTramiteId = t.id AND p.dependenciaId IN :deps))
           AND (:tipo = '' OR e.tipoEvento = :tipo)
           AND (:texto = '' OR LOWER(s.numero) LIKE :texto OR LOWER(COALESCE(s.numeroExpediente, '')) LIKE :texto
                OR LOWER(e.actor) LIKE :texto OR LOWER(e.detalle) LIKE :texto)
         ORDER BY e.fechaHora DESC, e.id DESC
        """)
    List<Object[]> eventosTramites(@Param("deps") Collection<Integer> deps, @Param("desde") LocalDateTime desde,
                                   @Param("hasta") LocalDateTime hasta, @Param("tipo") String tipo, @Param("texto") String texto,
                                   Pageable pagina);

    @Query("SELECT DISTINCT e.tipoEvento FROM EventoSolicitud e ORDER BY e.tipoEvento")
    List<String> tiposDeEvento();

    // Lo que hizo un funcionario en los trámites: la bitácora guarda "Nombre (usuario)"
    @Query("""
        SELECT e, s FROM EventoSolicitud e, SolicitudTramite s
         WHERE s.id = e.solicitudId AND e.actorTipo = 'FUNCIONARIO' AND e.actor LIKE :sufijo
           AND e.fechaHora >= :desde AND e.fechaHora < :hasta
         ORDER BY e.fechaHora DESC
        """)
    List<Object[]> eventosDeFuncionario(@Param("sufijo") String sufijo, @Param("desde") LocalDateTime desde,
                                        @Param("hasta") LocalDateTime hasta, Pageable pagina);

    @Query("""
        SELECT a FROM AuditoriaDocumento a JOIN FETCH a.documento
         WHERE a.usuarioUsername = :username AND a.fechaHora >= :desde AND a.fechaHora < :hasta
         ORDER BY a.fechaHora DESC
        """)
    List<AuditoriaDocumento> expedientesDeUsuario(@Param("username") String username, @Param("desde") LocalDateTime desde,
                                                 @Param("hasta") LocalDateTime hasta, Pageable pagina);

    @Query("""
        SELECT a FROM AuditoriaSistema a
         WHERE a.usuario.id = :usuarioId AND a.fechaHora >= :desde AND a.fechaHora < :hasta
         ORDER BY a.fechaHora DESC
        """)
    List<AuditoriaSistema> sistemaDeUsuario(@Param("usuarioId") Integer usuarioId, @Param("desde") LocalDateTime desde,
                                            @Param("hasta") LocalDateTime hasta, Pageable pagina);

    // Cambios en la configuración de los trámites y consultas a datos sensibles
    @Query("""
        SELECT a FROM AuditoriaSistema a JOIN FETCH a.usuario
         WHERE a.entidad IN ('TIPO_TRAMITE', 'TRAMITES', 'AUDITORIA')
           AND a.fechaHora >= :desde AND a.fechaHora < :hasta
         ORDER BY a.fechaHora DESC, a.id DESC
        """)
    List<AuditoriaSistema> cambiosDeConfiguracion(@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta,
                                                 Pageable pagina);
}
