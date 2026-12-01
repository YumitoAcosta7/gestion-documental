package py.gov.asuncion.tic.gestion_documental.domain;

// Roles de la Fase 2 (docs/diseno-fase2-multiarea.md §3.1): siempre van con un ámbito y una vigencia
public enum RolAsignacion {
    ADMIN_SISTEMA,
    MESA_ENTRADA,
    RESPONSABLE,
    OPERADOR,
    CONSULTA,
    AUDITOR     // ve las decisiones de los trámites por funcionario y las exporta (V31); no tramita
}
