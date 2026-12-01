-- =====================================================================
-- Gestión Documental - Migración V32: configuración de trámites desde la pantalla,
-- ingreso presencial, consultas entre oficinas, avisos al contribuyente e inicios de sesión
-- (docs/diseno-piloto-portal-tramites.md)
--
-- 1. Versiones de los trámites: un trámite publicado no se modifica. Para cambiarlo se crea
--    una versión nueva (borrador), la envía a revisión una persona y la publica OTRA. Las
--    solicitudes en curso siguen con la versión con la que empezaron.
-- 2. Rol CONFIGURADOR (configura trámites) en las asignaciones.
-- 3. Origen de la solicitud (portal o mesa presencial) y contribuyentes cargados en la mesa.
-- 4. Consultas a otra oficina durante un paso (desvío con retorno).
-- 5. Avisos al contribuyente (portal y correo), con su estado de envío.
-- 6. Inicios de sesión (exitosos y fallidos), inmutables.
-- No borra datos. Idempotente.
-- =====================================================================

-- 1. Versiones ---------------------------------------------------------------------------
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS familia VARCHAR(40);
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS estado VARCHAR(20) NOT NULL DEFAULT 'BORRADOR';
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS creado_por_id INTEGER REFERENCES usuarios (id) ON DELETE RESTRICT;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS fecha_creacion TIMESTAMP NOT NULL DEFAULT now();
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS enviado_revision_por_id INTEGER REFERENCES usuarios (id) ON DELETE RESTRICT;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS fecha_envio_revision TIMESTAMP;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS publicado_por_id INTEGER REFERENCES usuarios (id) ON DELETE RESTRICT;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS fecha_publicacion TIMESTAMP;
ALTER TABLE tipos_tramite ADD COLUMN IF NOT EXISTS motivo_devolucion TEXT;

UPDATE tipos_tramite SET familia = codigo WHERE familia IS NULL;
UPDATE tipos_tramite SET estado = 'PUBLICADO' WHERE publicado_portal AND estado = 'BORRADOR';
ALTER TABLE tipos_tramite ALTER COLUMN familia SET NOT NULL;

ALTER TABLE tipos_tramite DROP CONSTRAINT IF EXISTS chk_tipo_estado;
ALTER TABLE tipos_tramite ADD CONSTRAINT chk_tipo_estado CHECK (estado IN ('BORRADOR', 'EN_REVISION', 'PUBLICADO', 'RETIRADO'));
ALTER TABLE tipos_tramite DROP CONSTRAINT IF EXISTS chk_tipo_publicado;
ALTER TABLE tipos_tramite ADD CONSTRAINT chk_tipo_publicado CHECK (publicado_portal = (estado = 'PUBLICADO'));
-- Cuatro ojos: quien envió a revisión no publica
ALTER TABLE tipos_tramite DROP CONSTRAINT IF EXISTS chk_tipo_publicador_distinto;
ALTER TABLE tipos_tramite ADD CONSTRAINT chk_tipo_publicador_distinto
    CHECK (publicado_por_id IS NULL OR enviado_revision_por_id IS NULL OR publicado_por_id <> enviado_revision_por_id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_tipo_familia_version ON tipos_tramite (familia, version);
-- Una sola versión publicada y un solo borrador o revisión por trámite
CREATE UNIQUE INDEX IF NOT EXISTS uq_tipo_publicado ON tipos_tramite (familia) WHERE estado = 'PUBLICADO';
CREATE UNIQUE INDEX IF NOT EXISTS uq_tipo_en_edicion ON tipos_tramite (familia) WHERE estado IN ('BORRADOR', 'EN_REVISION');

-- 2. Rol CONFIGURADOR ---------------------------------------------------------------------
ALTER TABLE asignaciones DROP CONSTRAINT IF EXISTS chk_asignaciones_rol;
ALTER TABLE asignaciones ADD CONSTRAINT chk_asignaciones_rol
    CHECK (rol IN ('ADMIN_SISTEMA', 'MESA_ENTRADA', 'RESPONSABLE', 'OPERADOR', 'CONSULTA', 'AUDITOR', 'CONFIGURADOR'));

-- 3. Origen e ingreso presencial ----------------------------------------------------------
ALTER TABLE solicitudes_tramite ADD COLUMN IF NOT EXISTS origen VARCHAR(20) NOT NULL DEFAULT 'PORTAL';
ALTER TABLE solicitudes_tramite DROP CONSTRAINT IF EXISTS chk_solicitud_origen;
ALTER TABLE solicitudes_tramite ADD CONSTRAINT chk_solicitud_origen CHECK (origen IN ('PORTAL', 'PRESENCIAL'));
ALTER TABLE solicitudes_tramite ADD COLUMN IF NOT EXISTS registrada_por_id INTEGER REFERENCES usuarios (id) ON DELETE RESTRICT;

ALTER TABLE ciudadanos DROP CONSTRAINT IF EXISTS ciudadanos_proveedor_identidad_check;
ALTER TABLE ciudadanos DROP CONSTRAINT IF EXISTS chk_ciudadano_proveedor;
ALTER TABLE ciudadanos ADD CONSTRAINT chk_ciudadano_proveedor CHECK (proveedor_identidad IN ('MITIC', 'SIMULADO', 'PRESENCIAL'));

-- Pago en la caja municipal (ingreso presencial): el recibo queda como referencia
ALTER TABLE pagos_solicitud ADD COLUMN IF NOT EXISTS registrado_por_id INTEGER REFERENCES usuarios (id) ON DELETE RESTRICT;

-- 4. Consultas a otra oficina (desvío con retorno) ----------------------------------------
CREATE TABLE IF NOT EXISTS consultas_tramite (
    id                      BIGSERIAL    PRIMARY KEY,
    solicitud_id            BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    paso_orden              INTEGER      NOT NULL,
    dependencia_origen_id   INTEGER      NOT NULL REFERENCES dependencias (id) ON DELETE RESTRICT,
    dependencia_destino_id  INTEGER      NOT NULL REFERENCES dependencias (id) ON DELETE RESTRICT,
    pregunta                TEXT         NOT NULL,
    solicitada_por_id       INTEGER      NOT NULL REFERENCES usuarios (id) ON DELETE RESTRICT,
    fecha_solicitud         TIMESTAMP    NOT NULL DEFAULT now(),
    estado                  VARCHAR(20)  NOT NULL CHECK (estado IN ('PENDIENTE', 'RESPONDIDA', 'RETIRADA')),
    respuesta               TEXT,
    respondida_por_id       INTEGER      REFERENCES usuarios (id) ON DELETE RESTRICT,
    fecha_respuesta         TIMESTAMP,
    nombre_original         VARCHAR(255),
    ruta_almacenamiento     VARCHAR(500),
    sha256                  VARCHAR(64),
    CONSTRAINT chk_consulta_destino CHECK (dependencia_destino_id <> dependencia_origen_id),
    CONSTRAINT chk_consulta_respondida CHECK (estado <> 'RESPONDIDA' OR (respuesta IS NOT NULL AND respondida_por_id IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS ix_consultas_destino ON consultas_tramite (dependencia_destino_id, estado);
CREATE INDEX IF NOT EXISTS ix_consultas_solicitud ON consultas_tramite (solicitud_id);

-- 5. Avisos al contribuyente --------------------------------------------------------------
CREATE TABLE IF NOT EXISTS avisos_ciudadano (
    id              BIGSERIAL    PRIMARY KEY,
    ciudadano_id    BIGINT       NOT NULL REFERENCES ciudadanos (id) ON DELETE RESTRICT,
    solicitud_id    BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    asunto          VARCHAR(200) NOT NULL,
    cuerpo          TEXT         NOT NULL,
    fecha_creacion  TIMESTAMP    NOT NULL DEFAULT now(),
    leido           BOOLEAN      NOT NULL DEFAULT false,
    correo_destino  VARCHAR(150),
    correo_estado   VARCHAR(20)  NOT NULL CHECK (correo_estado IN ('SIN_CORREO', 'PENDIENTE', 'ENVIADO', 'FALLIDO', 'SIMULADO')),
    correo_intentos INTEGER      NOT NULL DEFAULT 0,
    correo_fecha    TIMESTAMP,
    correo_error    VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS ix_avisos_ciudadano ON avisos_ciudadano (ciudadano_id, fecha_creacion DESC);
CREATE INDEX IF NOT EXISTS ix_avisos_pendientes ON avisos_ciudadano (correo_estado) WHERE correo_estado = 'PENDIENTE';

-- 6. Inicios de sesión --------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inicios_sesion (
    id            BIGSERIAL    PRIMARY KEY,
    fecha_hora    TIMESTAMP    NOT NULL DEFAULT now(),
    tipo          VARCHAR(20)  NOT NULL CHECK (tipo IN ('INTERNO', 'PORTAL')),
    cuenta        VARCHAR(150) NOT NULL,
    usuario_id    INTEGER      REFERENCES usuarios (id) ON DELETE RESTRICT,
    exito         BOOLEAN      NOT NULL,
    motivo        VARCHAR(100),
    direccion_ip  VARCHAR(45),
    navegador     VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS ix_inicios_fecha ON inicios_sesion (fecha_hora DESC);
CREATE INDEX IF NOT EXISTS ix_inicios_cuenta ON inicios_sesion (cuenta, fecha_hora DESC);

DROP TRIGGER IF EXISTS trg_inicios_sesion_inmutable ON inicios_sesion;
CREATE TRIGGER trg_inicios_sesion_inmutable BEFORE UPDATE OR DELETE ON inicios_sesion
    FOR EACH ROW EXECUTE FUNCTION fn_bitacora_inmutable();
DROP TRIGGER IF EXISTS trg_inicios_sesion_sin_truncate ON inicios_sesion;
CREATE TRIGGER trg_inicios_sesion_sin_truncate BEFORE TRUNCATE ON inicios_sesion
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bitacora_inmutable();
