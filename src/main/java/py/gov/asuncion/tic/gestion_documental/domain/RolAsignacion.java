package py.gov.asuncion.tic.gestion_documental.domain;

// Roles de la Fase 2 (docs/diseno-fase2-multiarea.md §3.1): siempre van con un ámbito y una vigencia
public enum RolAsignacion {
    ADMIN_SISTEMA,
    MESA_ENTRADA,
    RESPONSABLE,
    OPERADOR,
    CONSULTA,
    AUDITOR,    // auditoría: decisiones por funcionario, actividad de usuarios e inicios de sesión (V31); no tramita
    CONFIGURADOR // crea y mapea los trámites; publicar exige a otro configurador (V32); no tramita
}
