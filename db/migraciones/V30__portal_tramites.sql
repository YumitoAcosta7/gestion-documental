-- =====================================================================
-- Gestión Documental - Migración V30: trámites mapeados y portal del contribuyente
-- (docs/diseno-piloto-portal-tramites.md)
--
-- Tablas nuevas: no cambia datos existentes. Carga el trámite piloto (informe de uso
-- de suelo, GEO 9/8/14) sin publicarlo en el portal: se publica cuando la DPU confirme
-- requisitos, oficina y plazo. Idempotente.
-- =====================================================================

-- Catálogo de trámites --------------------------------------------------------------

CREATE TABLE IF NOT EXISTS tipos_tramite (
    id                       SERIAL       PRIMARY KEY,
    codigo                   VARCHAR(40)  NOT NULL UNIQUE,
    nombre                   VARCHAR(200) NOT NULL,
    descripcion              TEXT,
    dependencia_recepcion_id INTEGER      NOT NULL REFERENCES dependencias (id) ON DELETE RESTRICT,
    publicado_portal         BOOLEAN      NOT NULL DEFAULT false,
    activo                   BOOLEAN      NOT NULL DEFAULT true,
    tasa_guaranies           BIGINT       CHECK (tasa_guaranies IS NULL OR tasa_guaranies > 0),
    dias_admision            INTEGER      NOT NULL DEFAULT 2 CHECK (dias_admision BETWEEN 1 AND 60),
    dias_observacion         INTEGER      NOT NULL DEFAULT 10 CHECK (dias_observacion BETWEEN 1 AND 90),
    referencia_geo           VARCHAR(20)
);

CREATE TABLE IF NOT EXISTS pasos_tramite (
    id               SERIAL       PRIMARY KEY,
    tipo_tramite_id  INTEGER      NOT NULL REFERENCES tipos_tramite (id) ON DELETE RESTRICT,
    orden            INTEGER      NOT NULL CHECK (orden >= 1),
    nombre           VARCHAR(200) NOT NULL,
    dependencia_id   INTEGER      NOT NULL REFERENCES dependencias (id) ON DELETE RESTRICT,
    dias_habiles     INTEGER      NOT NULL CHECK (dias_habiles BETWEEN 1 AND 120),
    tipo_documento   VARCHAR(20)  NOT NULL CHECK (tipo_documento IN ('INFORME', 'DICTAMEN', 'PROVIDENCIA', 'RESOLUCION', 'CERTIFICADO')),
    CONSTRAINT uq_paso_orden UNIQUE (tipo_tramite_id, orden)
);

CREATE TABLE IF NOT EXISTS requisitos_tramite (
    id               SERIAL       PRIMARY KEY,
    tipo_tramite_id  INTEGER      NOT NULL REFERENCES tipos_tramite (id) ON DELETE RESTRICT,
    orden            INTEGER      NOT NULL CHECK (orden >= 1),
    descripcion      VARCHAR(300) NOT NULL,
    obligatorio      BOOLEAN      NOT NULL DEFAULT true,
    CONSTRAINT uq_requisito_orden UNIQUE (tipo_tramite_id, orden)
);

CREATE TABLE IF NOT EXISTS campos_tramite (
    id               SERIAL       PRIMARY KEY,
    tipo_tramite_id  INTEGER      NOT NULL REFERENCES tipos_tramite (id) ON DELETE RESTRICT,
    orden            INTEGER      NOT NULL CHECK (orden >= 1),
    clave            VARCHAR(40)  NOT NULL CHECK (clave ~ '^[a-z][a-z0-9_]*$'),
    etiqueta         VARCHAR(150) NOT NULL,
    ayuda            VARCHAR(300),
    obligatorio      BOOLEAN      NOT NULL DEFAULT true,
    largo_maximo     INTEGER      NOT NULL DEFAULT 200 CHECK (largo_maximo BETWEEN 1 AND 2000),
    CONSTRAINT uq_campo_orden UNIQUE (tipo_tramite_id, orden),
    CONSTRAINT uq_campo_clave UNIQUE (tipo_tramite_id, clave)
);

-- Contribuyentes ----------------------------------------------------------------------

-- Una fila por persona identificada en el portal. Los datos vienen del proveedor de
-- identidad (MITIC); el correo y el teléfono los puede completar la persona.
CREATE TABLE IF NOT EXISTS ciudadanos (
    id                   BIGSERIAL    PRIMARY KEY,
    documento_identidad  VARCHAR(20)  NOT NULL UNIQUE,
    nombres              VARCHAR(150) NOT NULL,
    apellidos            VARCHAR(150) NOT NULL,
    correo               VARCHAR(150),
    telefono             VARCHAR(40),
    proveedor_identidad  VARCHAR(20)  NOT NULL CHECK (proveedor_identidad IN ('MITIC', 'SIMULADO')),
    nivel_verificacion   VARCHAR(40),
    fecha_alta           TIMESTAMP    NOT NULL DEFAULT now(),
    ultimo_ingreso       TIMESTAMP
);

-- Solicitudes ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS series_solicitudes (
    anio    INTEGER PRIMARY KEY,
    ultimo  INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS solicitudes_tramite (
    id                     BIGSERIAL    PRIMARY KEY,
    numero                 VARCHAR(20)  NOT NULL UNIQUE,
    tipo_tramite_id        INTEGER      NOT NULL REFERENCES tipos_tramite (id) ON DELETE RESTRICT,
    ciudadano_id           BIGINT       NOT NULL REFERENCES ciudadanos (id) ON DELETE RESTRICT,
    estado                 VARCHAR(20)  NOT NULL CHECK (estado IN ('PENDIENTE_PAGO', 'PRESENTADA', 'OBSERVADA', 'EN_TRAMITE', 'FINALIZADA', 'RECHAZADA', 'DESISTIDA')),
    resultado              VARCHAR(20)  CHECK (resultado IN ('APROBADO', 'DENEGADO')),
    numero_expediente      VARCHAR(30)  UNIQUE,
    paso_actual            INTEGER,
    declaracion_jurada     BOOLEAN      NOT NULL,
    huella_presentacion    VARCHAR(64)  NOT NULL,
    fecha_creacion         TIMESTAMP    NOT NULL DEFAULT now(),
    fecha_presentacion     TIMESTAMP,
    fecha_admision         TIMESTAMP,
    fecha_finalizacion     TIMESTAMP,
    plazo_vence            DATE,
    observacion            TEXT,
    version                INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT chk_solicitud_declaracion CHECK (declaracion_jurada),
    CONSTRAINT chk_solicitud_resultado CHECK ((estado = 'FINALIZADA') = (resultado IS NOT NULL)),
    CONSTRAINT chk_solicitud_expediente CHECK (estado NOT IN ('EN_TRAMITE', 'FINALIZADA') OR numero_expediente IS NOT NULL),
    CONSTRAINT chk_solicitud_paso CHECK (estado <> 'EN_TRAMITE' OR paso_actual IS NOT NULL)
);

CREATE INDEX IF NOT EXISTS ix_solicitudes_ciudadano ON solicitudes_tramite (ciudadano_id, fecha_creacion DESC);
CREATE INDEX IF NOT EXISTS ix_solicitudes_abiertas  ON solicitudes_tramite (tipo_tramite_id, estado)
    WHERE estado IN ('PENDIENTE_PAGO', 'PRESENTADA', 'OBSERVADA', 'EN_TRAMITE');

CREATE TABLE IF NOT EXISTS datos_solicitud (
    id            BIGSERIAL     PRIMARY KEY,
    solicitud_id  BIGINT        NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    clave         VARCHAR(40)   NOT NULL,
    etiqueta      VARCHAR(150)  NOT NULL,
    valor         VARCHAR(2000) NOT NULL,
    CONSTRAINT uq_dato_solicitud UNIQUE (solicitud_id, clave)
);

-- Adjuntos del contribuyente: nunca se borran; una corrección agrega una versión nueva
CREATE TABLE IF NOT EXISTS adjuntos_solicitud (
    id                 BIGSERIAL     PRIMARY KEY,
    solicitud_id       BIGINT        NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    requisito_id       INTEGER       REFERENCES requisitos_tramite (id) ON DELETE RESTRICT,
    nombre_original    VARCHAR(255)  NOT NULL,
    ruta_almacenamiento VARCHAR(500) NOT NULL,
    sha256             VARCHAR(64)   NOT NULL,
    tamanio_bytes      BIGINT        NOT NULL,
    fecha_subida       TIMESTAMP     NOT NULL DEFAULT now(),
    vigente            BOOLEAN       NOT NULL DEFAULT true
);

CREATE INDEX IF NOT EXISTS ix_adjuntos_solicitud ON adjuntos_solicitud (solicitud_id);

CREATE TABLE IF NOT EXISTS pagos_solicitud (
    id                  BIGSERIAL    PRIMARY KEY,
    solicitud_id        BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    monto_guaranies     BIGINT       NOT NULL CHECK (monto_guaranies > 0),
    estado              VARCHAR(20)  NOT NULL CHECK (estado IN ('PENDIENTE', 'PAGADO', 'FALLIDO')),
    proveedor           VARCHAR(30)  NOT NULL,
    referencia          VARCHAR(80)  NOT NULL UNIQUE,
    fecha_creacion      TIMESTAMP    NOT NULL DEFAULT now(),
    fecha_confirmacion  TIMESTAMP,
    CONSTRAINT chk_pago_confirmado CHECK (estado <> 'PAGADO' OR fecha_confirmacion IS NOT NULL)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_pago_pagado ON pagos_solicitud (solicitud_id) WHERE estado = 'PAGADO';

-- Lo que produce cada paso: lo carga un técnico y lo aprueba otra persona
CREATE TABLE IF NOT EXISTS informes_tramite (
    id                   BIGSERIAL    PRIMARY KEY,
    solicitud_id         BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    paso_orden           INTEGER      NOT NULL,
    resultado_propuesto  VARCHAR(20)  NOT NULL CHECK (resultado_propuesto IN ('APROBADO', 'DENEGADO')),
    resumen              TEXT         NOT NULL,
    nombre_original      VARCHAR(255) NOT NULL,
    ruta_almacenamiento  VARCHAR(500) NOT NULL,
    sha256               VARCHAR(64)  NOT NULL,
    estado               VARCHAR(20)  NOT NULL CHECK (estado IN ('PROPUESTO', 'APROBADO', 'DEVUELTO')),
    cargado_por_id       INTEGER      NOT NULL REFERENCES usuarios (id) ON DELETE RESTRICT,
    fecha_carga          TIMESTAMP    NOT NULL DEFAULT now(),
    revisado_por_id      INTEGER      REFERENCES usuarios (id) ON DELETE RESTRICT,
    fecha_revision       TIMESTAMP,
    motivo_devolucion    TEXT,
    CONSTRAINT chk_informe_revisor_distinto CHECK (revisado_por_id IS NULL OR revisado_por_id <> cargado_por_id),
    CONSTRAINT chk_informe_revisado CHECK (estado = 'PROPUESTO' OR (revisado_por_id IS NOT NULL AND fecha_revision IS NOT NULL)),
    CONSTRAINT chk_informe_devuelto CHECK (estado <> 'DEVUELTO' OR motivo_devolucion IS NOT NULL)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_informe_propuesto ON informes_tramite (solicitud_id) WHERE estado = 'PROPUESTO';

-- Resultado entregado al contribuyente, verificable por cualquiera con el código
CREATE TABLE IF NOT EXISTS documentos_emitidos (
    id                   BIGSERIAL    PRIMARY KEY,
    solicitud_id         BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    informe_id           BIGINT       NOT NULL REFERENCES informes_tramite (id) ON DELETE RESTRICT,
    codigo_verificacion  VARCHAR(20)  NOT NULL UNIQUE,
    ruta_almacenamiento  VARCHAR(500) NOT NULL,
    sha256               VARCHAR(64)  NOT NULL,
    emitido_por_id       INTEGER      NOT NULL REFERENCES usuarios (id) ON DELETE RESTRICT,
    fecha_emision        TIMESTAMP    NOT NULL DEFAULT now()
);

-- Bitácora: inmutable, como las del resto del sistema. Usa fn_bitacora_inmutable() de la V14,
-- sin redefinirla: después de proteger_bitacoras.sh su dueño ya no es el usuario de la aplicación.
CREATE TABLE IF NOT EXISTS eventos_solicitud (
    id                 BIGSERIAL    PRIMARY KEY,
    solicitud_id       BIGINT       NOT NULL REFERENCES solicitudes_tramite (id) ON DELETE RESTRICT,
    tipo_evento        VARCHAR(40)  NOT NULL,
    estado_anterior    VARCHAR(20),
    estado_nuevo       VARCHAR(20),
    detalle            TEXT         NOT NULL,
    visible_ciudadano  BOOLEAN      NOT NULL,
    actor_tipo         VARCHAR(20)  NOT NULL CHECK (actor_tipo IN ('CIUDADANO', 'FUNCIONARIO', 'SISTEMA')),
    actor              VARCHAR(200) NOT NULL,
    dependencia        VARCHAR(200),
    direccion_ip       VARCHAR(45),
    fecha_hora         TIMESTAMP    NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_eventos_solicitud ON eventos_solicitud (solicitud_id, fecha_hora);

DROP TRIGGER IF EXISTS trg_eventos_solicitud_inmutable ON eventos_solicitud;
CREATE TRIGGER trg_eventos_solicitud_inmutable
    BEFORE UPDATE OR DELETE ON eventos_solicitud
    FOR EACH ROW EXECUTE FUNCTION fn_bitacora_inmutable();

DROP TRIGGER IF EXISTS trg_eventos_solicitud_sin_truncate ON eventos_solicitud;
CREATE TRIGGER trg_eventos_solicitud_sin_truncate
    BEFORE TRUNCATE ON eventos_solicitud
    FOR EACH STATEMENT EXECUTE FUNCTION fn_bitacora_inmutable();

-- Trámite piloto: informe de uso de suelo (GEO 9/8/14) ---------------------------------
-- Valores provisorios, a confirmar con la DPU. Si la dependencia no existe, no se carga nada.

INSERT INTO tipos_tramite (codigo, nombre, descripcion, dependencia_recepcion_id, publicado_portal, tasa_guaranies,
                           dias_admision, dias_observacion, referencia_geo)
SELECT 'USO-SUELO-COMERCIAL',
       'Informe de uso de suelo para licencia y patente comercial',
       'Informa si la actividad comercial prevista está permitida en el inmueble según el plan regulador. Es el paso previo para solicitar la licencia y la patente comercial.',
       d.id, false, NULL, 2, 10, '9/8/14'
  FROM dependencias d
 WHERE d.sigla = 'DPU-D03-U01'
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO pasos_tramite (tipo_tramite_id, orden, nombre, dependencia_id, dias_habiles, tipo_documento)
SELECT t.id, 1, 'Informe técnico de uso de suelo', t.dependencia_recepcion_id, 2, 'INFORME'
  FROM tipos_tramite t
 WHERE t.codigo = 'USO-SUELO-COMERCIAL'
ON CONFLICT (tipo_tramite_id, orden) DO NOTHING;

INSERT INTO requisitos_tramite (tipo_tramite_id, orden, descripcion, obligatorio)
SELECT t.id, r.orden, r.descripcion, r.obligatorio
  FROM tipos_tramite t
 CROSS JOIN (VALUES
       (1, 'Título de propiedad, contrato de alquiler o constancia catastral del inmueble', true),
       (2, 'Plano o croquis de ubicación del local', true),
       (3, 'Otro documento que quiera aportar', false)) AS r (orden, descripcion, obligatorio)
 WHERE t.codigo = 'USO-SUELO-COMERCIAL'
ON CONFLICT (tipo_tramite_id, orden) DO NOTHING;

INSERT INTO campos_tramite (tipo_tramite_id, orden, clave, etiqueta, ayuda, obligatorio, largo_maximo)
SELECT t.id, c.orden, c.clave, c.etiqueta, c.ayuda, c.obligatorio, c.largo_maximo
  FROM tipos_tramite t
 CROSS JOIN (VALUES
       (1, 'cuenta_catastral', 'Cuenta corriente catastral', 'Figura en la boleta del impuesto inmobiliario. Ejemplo: 10-0123-04', true, 30),
       (2, 'direccion', 'Dirección del inmueble', 'Calle, número y barrio', true, 200),
       (3, 'actividad', 'Actividad comercial prevista', 'Por ejemplo: despensa, peluquería, oficina administrativa', true, 300),
       (4, 'superficie_m2', 'Superficie del local (m²)', NULL, false, 10)) AS c (orden, clave, etiqueta, ayuda, obligatorio, largo_maximo)
 WHERE t.codigo = 'USO-SUELO-COMERCIAL'
ON CONFLICT (tipo_tramite_id, orden) DO NOTHING;
