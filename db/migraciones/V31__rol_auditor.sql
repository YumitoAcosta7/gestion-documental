-- =====================================================================
-- Gestión Documental - Migración V31: rol AUDITOR
-- (docs/diseno-piloto-portal-tramites.md, "Datos sensibles de las decisiones")
--
-- El rol AUDITOR habilita ver las decisiones de los trámites por funcionario y
-- exportarlas. Como toda asignación, la aprueba otro administrador (V17).
-- Solo amplía la lista de roles permitidos: no cambia datos. Idempotente.
-- =====================================================================

-- La restricción de la V8 se creó sin nombre: se busca por su definición
DO $$
DECLARE
    restriccion TEXT;
BEGIN
    FOR restriccion IN
        SELECT con.conname
          FROM pg_constraint con
          JOIN pg_class rel ON rel.oid = con.conrelid
         WHERE rel.relname = 'asignaciones' AND con.contype = 'c'
           AND pg_get_constraintdef(con.oid) LIKE '%rol%'
           AND pg_get_constraintdef(con.oid) LIKE '%CONSULTA%'
    LOOP
        EXECUTE format('ALTER TABLE asignaciones DROP CONSTRAINT %I', restriccion);
    END LOOP;
END $$;

ALTER TABLE asignaciones ADD CONSTRAINT chk_asignaciones_rol
    CHECK (rol IN ('ADMIN_SISTEMA', 'MESA_ENTRADA', 'RESPONSABLE', 'OPERADOR', 'CONSULTA', 'AUDITOR'));
