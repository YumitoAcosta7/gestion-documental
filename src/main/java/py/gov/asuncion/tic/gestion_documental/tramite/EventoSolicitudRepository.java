package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventoSolicitudRepository extends JpaRepository<EventoSolicitud, Long> {

    List<EventoSolicitud> findBySolicitudIdOrderByFechaHoraAscIdAsc(Long solicitudId);

    List<EventoSolicitud> findBySolicitudIdAndVisibleCiudadanoTrueOrderByFechaHoraAscIdAsc(Long solicitudId);

    List<EventoSolicitud> findBySolicitudIdInAndTipoEventoInOrderByFechaHoraAscIdAsc(java.util.Collection<Long> solicitudIds,
                                                                                    java.util.Collection<String> tipos);
}
