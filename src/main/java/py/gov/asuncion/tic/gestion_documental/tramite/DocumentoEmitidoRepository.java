package py.gov.asuncion.tic.gestion_documental.tramite;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DocumentoEmitidoRepository extends JpaRepository<DocumentoEmitido, Long> {

    Optional<DocumentoEmitido> findByCodigoVerificacion(String codigoVerificacion);

    Optional<DocumentoEmitido> findFirstBySolicitudIdOrderByFechaEmisionDesc(Long solicitudId);

    boolean existsByCodigoVerificacion(String codigoVerificacion);
}
