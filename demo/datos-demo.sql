-- =====================================================================
-- DATOS DE DEMOSTRACIÓN (perfil "demo", demo/README.md). Todo es inventado.
-- Hibernate ya creó las tablas de las entidades (ddl-auto=create). Este archivo agrega lo que en
-- producción ponen las migraciones (series, reglas de la base) y carga organigrama, usuarios,
-- tres trámites mapeados de GEO y unos 90 días de historia relativa a la fecha de arranque.
-- Cada sentencia termina con una línea "@@" (spring.sql.init.separator).
-- =====================================================================

-- ── Tablas y reglas que en producción crean las migraciones ─────────────────────────
CREATE TABLE IF NOT EXISTS series_cuti (dependencia_id INTEGER NOT NULL, anio INTEGER NOT NULL, ultimo INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (dependencia_id, anio))
@@
CREATE TABLE IF NOT EXISTS series_solicitudes (anio INTEGER PRIMARY KEY, ultimo INTEGER NOT NULL)
@@
CREATE TABLE IF NOT EXISTS reglas_derivacion (id SERIAL PRIMARY KEY, origen_id INTEGER NOT NULL, destino_id INTEGER NOT NULL, motivo VARCHAR(200) NOT NULL, activa BOOLEAN NOT NULL DEFAULT TRUE, fecha_hora_creacion TIMESTAMP NOT NULL DEFAULT now())
@@
CREATE TABLE IF NOT EXISTS organigrama_version (id SMALLINT PRIMARY KEY DEFAULT 1, version BIGINT NOT NULL DEFAULT 1)
@@
INSERT INTO organigrama_version VALUES (1, 1) ON CONFLICT DO NOTHING
@@
CREATE UNIQUE INDEX IF NOT EXISTS uq_informe_propuesto ON informes_tramite (solicitud_id) WHERE estado = 'PROPUESTO'
@@
CREATE UNIQUE INDEX IF NOT EXISTS uq_pago_pagado ON pagos_solicitud (solicitud_id) WHERE estado = 'PAGADO'
@@
ALTER TABLE informes_tramite ADD CONSTRAINT chk_informe_revisor_distinto CHECK (revisado_por_id IS NULL OR revisado_por_id <> cargado_por_id)
@@

-- ── Organigrama (siglas de la Res. N° 887/2026) ─────────────────────────────────────
INSERT INTO niveles_jerarquicos (id, nombre, orden_nivel) VALUES
 (1, 'Intendencia', 1), (3, 'Dirección General', 3), (4, 'Dirección', 4), (6, 'Departamento', 6), (7, 'Unidad', 7)
@@
INSERT INTO dependencias (id, nombre, sigla, nivel_jerarquico_id, dependencia_padre_id, ruta, activo, es_interna_tic, es_mesa_entrada, recibe_externos) VALUES
 (1,  'Intendencia Municipal', 'INT', 1, NULL, '/1/', true, false, false, false),
 (10, 'Dirección de Secretaría General', 'DSG', 4, 1, '/1/10/', true, false, false, true),
 (11, 'Departamento Mesa Central de Entradas', 'DSG-D01', 6, 10, '/1/10/11/', true, false, true, true),
 (20, 'Dirección General de Desarrollo Urbano', 'DGDU', 3, 1, '/1/20/', true, false, false, false),
 (21, 'Dirección de Planeamiento Urbano', 'DPU', 4, 20, '/1/20/21/', true, false, false, false),
 (22, 'Departamento de Planificación Urbana y Territorial', 'DPU-D03', 6, 21, '/1/20/21/22/', true, false, false, false),
 (23, 'Unidad de Ordenamiento Urbano', 'DPU-D03-U01', 7, 22, '/1/20/21/22/23/', true, false, false, false),
 (30, 'Dirección General de Administración y Finanzas', 'DGAF', 3, 1, '/1/30/', true, false, false, false),
 (31, 'Dirección de Recaudaciones', 'DREC', 4, 30, '/1/30/31/', true, false, false, false),
 (32, 'Departamento de Atención al Contribuyente', 'DREC-D01', 6, 31, '/1/30/31/32/', true, false, false, false),
 (33, 'Unidad de Gestión Tributaria', 'DREC-D01-U01', 7, 32, '/1/30/31/32/33/', true, false, false, false),
 (34, 'Departamento de Liquidaciones', 'DREC-D02', 6, 31, '/1/30/31/34/', true, false, false, false),
 (35, 'Departamento de Patentes y Actividades', 'DREC-D03', 6, 31, '/1/30/31/35/', true, false, false, false),
 (36, 'Unidad de Patentes', 'DREC-D03-U01', 7, 35, '/1/30/31/35/36/', true, false, false, false)
@@

-- ── Usuarios de demostración (contraseña de todos: la del README) ───────────────────
INSERT INTO usuarios (id, nombre_completo, username, password_hash, dependencia_id, activo, debe_cambiar_contrasena) VALUES
 (1, 'Lucía Benítez (mesa central)',      'mesa',      '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 11, true, false),
 (2, 'Diego Ortiz (técnico urbanismo)',   'tecnico',   '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 23, true, false),
 (3, 'Ana Giménez (jefa urbanismo)',      'jefe',      '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 23, true, false),
 (4, 'Marcos Villalba (jefe urbanismo)',  'jefe2',     '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 23, true, false),
 (5, 'Sofía Rojas (analista tributaria)', 'analista',  '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 32, true, false),
 (6, 'Raúl Cáceres (jefe recaudaciones)', 'jefe_rec',  '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 31, true, false),
 (7, 'Elena Duarte (auditora)',           'auditora',  '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 1,  true, false),
 (8, 'Carla Núñez (configuradora)',       'configurador',  '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 1, true, false),
 (9, 'Pedro Acuña (configurador)',        'configurador2', '$2a$10$Cqz.a4qhdDXH2xaSsIk1KeLW2yWTBKpC6NF55Ad8CASIN21bjNUq2', 1, true, false)
@@
INSERT INTO asignaciones (usuario_id, rol, dependencia_ambito_id, incluye_subordinadas, vigente_desde, activa, es_suplencia, estado_aprobacion, fecha_hora_creacion) VALUES
 (1, 'MESA_ENTRADA', 11, false, DATE '2026-01-01', true, false, 'APROBADA', now()),
 (2, 'OPERADOR',     23, false, DATE '2026-01-01', true, false, 'APROBADA', now()),
 (3, 'RESPONSABLE',  23, false, DATE '2026-01-01', true, false, 'APROBADA', now()),
 (4, 'RESPONSABLE',  23, false, DATE '2026-01-01', true, false, 'APROBADA', now()),
 (5, 'OPERADOR',     31, true,  DATE '2026-01-01', true, false, 'APROBADA', now()),
 (6, 'RESPONSABLE',  31, true,  DATE '2026-01-01', true, false, 'APROBADA', now()),
 (7, 'AUDITOR',      1,  true,  DATE '2026-01-01', true, false, 'APROBADA', now()),
 (8, 'CONFIGURADOR', 1,  true,  DATE '2026-01-01', true, false, 'APROBADA', now()),
 (9, 'CONFIGURADOR', 1,  true,  DATE '2026-01-01', true, false, 'APROBADA', now())
@@
SELECT setval(pg_get_serial_sequence('niveles_jerarquicos', 'id'), 10)
@@
SELECT setval(pg_get_serial_sequence('dependencias', 'id'), 100)
@@
SELECT setval(pg_get_serial_sequence('usuarios', 'id'), 100)
@@

-- ── Trámites mapeados (recorridos tomados de GEO Expedientes) ───────────────────────
INSERT INTO tipos_tramite (codigo, nombre, descripcion, dependencia_recepcion_id, publicado_portal, activo, tasa_guaranies, dias_admision, dias_observacion, referencia_geo,
                           familia, version, estado, creado_por_id, publicado_por_id, fecha_creacion, fecha_publicacion) VALUES
 ('USO-SUELO-COMERCIAL', 'Informe de uso de suelo para licencia y patente comercial',
  'Informa si la actividad comercial prevista está permitida en el inmueble según el plan regulador. Es el paso previo para solicitar la licencia y la patente comercial.',
  23, true, true, 25000, 2, 10, '9/8/14', 'USO-SUELO-COMERCIAL', 1, 'PUBLICADO', 8, 9, now() - INTERVAL '200 days', now() - INTERVAL '199 days'),
 ('CIERRE-PATENTE', 'Cierre de patente comercial',
  'Da de baja la patente comercial de un local que cerró, previa verificación del estado de cuenta.',
  11, true, true, NULL, 1, 10, '1/1/4', 'CIERRE-PATENTE', 1, 'PUBLICADO', 8, 9, now() - INTERVAL '200 days', now() - INTERVAL '199 days'),
 ('CCT-INMUEBLE', 'Certificado de cumplimiento tributario del inmueble',
  'Certifica que el inmueble no tiene deudas con la Municipalidad. Lo piden las escribanías para transferencias e hipotecas.',
  32, true, true, 50000, 1, 5, '1/1/21', 'CCT-INMUEBLE', 1, 'PUBLICADO', 9, 8, now() - INTERVAL '200 days', now() - INTERVAL '199 days')
@@
INSERT INTO pasos_tramite (tipo_tramite_id, orden, nombre, dependencia_id, dias_habiles, tipo_documento)
SELECT t.id, p.orden, p.nombre, p.dep, p.dias, p.doc
  FROM tipos_tramite t
  JOIN (VALUES
   ('USO-SUELO-COMERCIAL', 1, 'Informe técnico de uso de suelo', 23, 2, 'INFORME'),
   ('CIERRE-PATENTE', 1, 'Verificar el estado de cuenta y cancelar la patente', 36, 5, 'RESOLUCION'),
   ('CCT-INMUEBLE', 1, 'Informe del inmueble', 34, 3, 'INFORME'),
   ('CCT-INMUEBLE', 2, 'Verificación de deudas', 33, 2, 'INFORME'),
   ('CCT-INMUEBLE', 3, 'Elaboración del certificado', 32, 2, 'CERTIFICADO'),
   ('CCT-INMUEBLE', 4, 'Verificación y firma del director', 31, 1, 'CERTIFICADO')
  ) AS p (codigo, orden, nombre, dep, dias, doc) ON p.codigo = t.codigo
@@
INSERT INTO requisitos_tramite (tipo_tramite_id, orden, descripcion, obligatorio)
SELECT t.id, r.orden, r.descripcion, r.obligatorio
  FROM tipos_tramite t
  JOIN (VALUES
   ('USO-SUELO-COMERCIAL', 1, 'Título de propiedad, contrato de alquiler o constancia catastral del inmueble', true),
   ('USO-SUELO-COMERCIAL', 2, 'Plano o croquis de ubicación del local', true),
   ('USO-SUELO-COMERCIAL', 3, 'Otro documento que quiera aportar', false),
   ('CIERRE-PATENTE', 1, 'Nota de solicitud de cierre firmada por el titular', true),
   ('CIERRE-PATENTE', 2, 'Constancia de cese de actividades ante la SET', true),
   ('CCT-INMUEBLE', 1, 'Título de propiedad o ficha catastral del inmueble', true),
   ('CCT-INMUEBLE', 2, 'Nota de la escribanía', false)
  ) AS r (codigo, orden, descripcion, obligatorio) ON r.codigo = t.codigo
@@
INSERT INTO campos_tramite (tipo_tramite_id, orden, clave, etiqueta, ayuda, obligatorio, largo_maximo)
SELECT t.id, c.orden, c.clave, c.etiqueta, c.ayuda, c.obligatorio, c.largo
  FROM tipos_tramite t
  JOIN (VALUES
   ('USO-SUELO-COMERCIAL', 1, 'cuenta_catastral', 'Cuenta corriente catastral', 'Figura en la boleta del impuesto inmobiliario. Ejemplo: 10-0123-04', true, 30),
   ('USO-SUELO-COMERCIAL', 2, 'direccion', 'Dirección del inmueble', 'Calle, número y barrio', true, 200),
   ('USO-SUELO-COMERCIAL', 3, 'actividad', 'Actividad comercial prevista', 'Por ejemplo: despensa, peluquería, oficina administrativa', true, 300),
   ('USO-SUELO-COMERCIAL', 4, 'superficie_m2', 'Superficie del local (m²)', NULL, false, 10),
   ('CIERRE-PATENTE', 1, 'numero_patente', 'Número de patente comercial', 'Figura en la boleta de la patente', true, 20),
   ('CIERRE-PATENTE', 2, 'ruc', 'RUC del titular', 'Ejemplo: 80012345-6', true, 20),
   ('CIERRE-PATENTE', 3, 'fecha_cese', 'Fecha de cese de actividades', 'Ejemplo: 15/11/2026', true, 10),
   ('CCT-INMUEBLE', 1, 'cuenta_catastral', 'Cuenta corriente catastral', 'Ejemplo: 10-0123-04', true, 30),
   ('CCT-INMUEBLE', 2, 'escribania', 'Escribanía solicitante', 'Nombre y número de registro', true, 150),
   ('CCT-INMUEBLE', 3, 'motivo', 'Para qué se solicita', 'Por ejemplo: transferencia, hipoteca', true, 150)
  ) AS c (codigo, orden, clave, etiqueta, ayuda, obligatorio, largo) ON c.codigo = t.codigo
@@

-- ── Contribuyentes ficticios ─────────────────────────────────────────────────────────
INSERT INTO ciudadanos (documento_identidad, nombres, apellidos, correo, proveedor_identidad, nivel_verificacion, fecha_alta)
SELECT (1000000 + n * 7919)::text, nombres[1 + n % 8], apellidos[1 + (n * 3) % 8], NULL, 'SIMULADO', 'SIMULADO', now() - INTERVAL '120 days'
  FROM generate_series(1, 24) AS n,
       (SELECT ARRAY['María', 'Carlos', 'Laura', 'Jorge', 'Paola', 'Hugo', 'Rocío', 'Martín'] AS nombres,
               ARRAY['González', 'Benítez', 'Martínez', 'Fernández', 'Báez', 'Aquino', 'Ramírez', 'Duarte'] AS apellidos) AS listas
@@

-- ── Historia: unos 90 días de solicitudes, relativa a hoy ───────────────────────────
-- Cada solicitud recorre los pasos de su trámite. Algunas se observan (el contribuyente tarda 3 días),
-- algunas no se admiten, otras se desisten, y las más recientes siguen abiertas en distintos pasos.
DO $$
DECLARE
    tipo RECORD;
    paso RECORD;
    i INTEGER;
    n INTEGER := 0;
    sid BIGINT;
    cid BIGINT;
    pres TIMESTAMP; adm TIMESTAMP; t TIMESTAMP; fin TIMESTAMP;
    dur INTEGER;
    abierta BOOLEAN;
    estado_final VARCHAR(20);
    operador INTEGER; resp1 INTEGER; resp2 INTEGER; mesa INTEGER;
    ultimo INTEGER;
    niega BOOLEAN;
    actor_mesa TEXT;
    prefijo TEXT;
BEGIN
    FOR tipo IN SELECT * FROM tipos_tramite ORDER BY id LOOP
        IF tipo.codigo = 'USO-SUELO-COMERCIAL' THEN operador := 2; resp1 := 3; resp2 := 4; mesa := 2; prefijo := 'DPU';
        ELSIF tipo.codigo = 'CIERRE-PATENTE' THEN operador := 5; resp1 := 6; resp2 := 6; mesa := 1; prefijo := 'DSG';
        ELSE operador := 5; resp1 := 6; resp2 := 6; mesa := 5; prefijo := 'DREC';
        END IF;
        SELECT nombre_completo || ' (' || username || ')' INTO actor_mesa FROM usuarios WHERE id = mesa;
        SELECT max(orden) INTO ultimo FROM pasos_tramite WHERE tipo_tramite_id = tipo.id;

        -- Hasta 2 días antes de hoy: las más recientes quedan en la mesa o en distintos pasos
        FOR i IN 1..(CASE WHEN tipo.codigo = 'USO-SUELO-COMERCIAL' THEN 45 ELSE 30 END) LOOP
            n := n + 1;
            pres := date_trunc('day', now()) - make_interval(days => 92 - i * (CASE WHEN tipo.codigo = 'USO-SUELO-COMERCIAL' THEN 2 ELSE 3 END)) + INTERVAL '9 hours';
            CONTINUE WHEN pres > now() - INTERVAL '1 day';
            SELECT id INTO cid FROM ciudadanos ORDER BY id OFFSET (n % 24) LIMIT 1;
            adm := pres + make_interval(days => 1 + (i % 3));

            INSERT INTO solicitudes_tramite (numero, tipo_tramite_id, ciudadano_id, estado, declaracion_jurada, huella_presentacion,
                                             fecha_creacion, fecha_presentacion, version, origen, registrada_por_id)
            VALUES ('SOL-HIST-' || lpad(n::text, 4, '0'), tipo.id, cid, 'PRESENTADA', true, md5(n::text) || md5(n::text), pres, pres, 0,
                    CASE WHEN n % 6 = 0 THEN 'PRESENCIAL' ELSE 'PORTAL' END, CASE WHEN n % 6 = 0 THEN mesa END)
            RETURNING id INTO sid;
            INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
            VALUES (sid, 'PRESENTACION', 'PRESENTADA', 'Solicitud presentada con declaración jurada.', true, 'CIUDADANO', 'Contribuyente', pres);

            -- Recién presentada: espera en la mesa
            IF adm > now() THEN
                UPDATE solicitudes_tramite SET plazo_vence = (pres + make_interval(days => tipo.dias_admision + 1))::date WHERE id = sid;
                CONTINUE;
            END IF;

            -- No admitida en la mesa
            IF i % 10 = 3 THEN
                UPDATE solicitudes_tramite SET estado = 'RECHAZADA', fecha_finalizacion = adm,
                       observacion = 'Falta ' || (CASE WHEN i % 2 = 0 THEN 'el documento del inmueble' ELSE 'el plano o croquis de ubicación' END)
                 WHERE id = sid;
                INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
                SELECT sid, 'RECHAZO', 'PRESENTADA', 'RECHAZADA', 'Solicitud no admitida: ' || observacion, true, 'FUNCIONARIO', actor_mesa, adm
                  FROM solicitudes_tramite WHERE id = sid;
                CONTINUE;
            END IF;

            UPDATE solicitudes_tramite SET estado = 'EN_TRAMITE', paso_actual = 1, fecha_admision = adm,
                   numero_expediente = prefijo || '-2026-H' || lpad(n::text, 5, '0')
             WHERE id = sid;
            INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
            VALUES (sid, 'ADMISION', 'PRESENTADA', 'EN_TRAMITE', 'Solicitud admitida. Expediente ' || prefijo || '-2026-H' || lpad(n::text, 5, '0') || '.',
                    true, 'FUNCIONARIO', actor_mesa, adm);

            -- Desistida por el contribuyente
            IF i % 9 = 0 AND adm + INTERVAL '2 days' < now() THEN
                UPDATE solicitudes_tramite SET estado = 'DESISTIDA', paso_actual = 1, fecha_finalizacion = adm + INTERVAL '2 days',
                       observacion = 'Ya no lo necesito' WHERE id = sid;
                INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
                VALUES (sid, 'DESISTIMIENTO', 'EN_TRAMITE', 'DESISTIDA', 'El contribuyente desistió: Ya no lo necesito', true, 'CIUDADANO', 'Contribuyente', adm + INTERVAL '2 days');
                CONTINUE;
            END IF;

            t := adm;
            abierta := false;
            FOR paso IN SELECT * FROM pasos_tramite WHERE tipo_tramite_id = tipo.id ORDER BY orden LOOP
                dur := 1 + ((i * 7 + paso.orden * 3) % 5);
                -- Uno de cada cuatro se observa en el primer paso: el contribuyente tarda 3 días en responder
                IF i % 4 = 0 AND paso.orden = 1 THEN
                    INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
                    VALUES (sid, 'OBSERVACION', 'EN_TRAMITE', 'OBSERVADA', 'Observación: el documento adjunto no se lee bien. Vuelva a escanearlo.',
                            true, 'FUNCIONARIO', (SELECT nombre_completo || ' (' || username || ')' FROM usuarios WHERE id = operador), t + INTERVAL '1 day');
                    INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
                    VALUES (sid, 'RESPUESTA_OBSERVACION', 'OBSERVADA', 'EN_TRAMITE', 'Respuesta: adjunto el documento escaneado de nuevo.',
                            true, 'CIUDADANO', 'Contribuyente', t + INTERVAL '4 days');
                    dur := dur + 3;
                END IF;
                fin := t + make_interval(days => dur);
                IF fin > now() THEN
                    UPDATE solicitudes_tramite SET paso_actual = paso.orden, plazo_vence = (t + make_interval(days => paso.dias_habiles + 1))::date WHERE id = sid;
                    abierta := true;
                    EXIT;
                END IF;
                -- Solo el último paso decide: los anteriores verifican y siguen
                niega := i % 5 = 0 AND paso.orden = ultimo;
                INSERT INTO informes_tramite (solicitud_id, paso_orden, resultado_propuesto, resumen, nombre_original, ruta_almacenamiento, sha256,
                                              estado, cargado_por_id, fecha_carga, revisado_por_id, fecha_revision)
                VALUES (sid, paso.orden, CASE WHEN niega THEN 'DENEGADO' ELSE 'APROBADO' END,
                        CASE WHEN niega THEN
                            CASE tipo.codigo WHEN 'USO-SUELO-COMERCIAL' THEN 'Zona residencial R2: la actividad no está admitida en esa cuadra según el plan regulador.'
                                             WHEN 'CIERRE-PATENTE' THEN 'El titular registra deudas pendientes de patente: no corresponde el cierre hasta regularizar.'
                                             ELSE 'El inmueble registra deuda del impuesto inmobiliario de 2025.' END
                        WHEN paso.orden < ultimo THEN paso.nombre || ': verificado sin observaciones.'
                        ELSE
                            CASE tipo.codigo WHEN 'USO-SUELO-COMERCIAL' THEN 'Zona comercial C1: la actividad está permitida.'
                                             WHEN 'CIERRE-PATENTE' THEN 'Estado de cuenta al día. Patente cancelada.'
                                             ELSE 'El inmueble no registra deudas. Certificado firmado.' END
                        END,
                        'informe.pdf', 'informe-ejemplo-demo.pdf', repeat('0', 64), 'APROBADO',
                        operador, fin - INTERVAL '3 hours', CASE WHEN i % 2 = 0 THEN resp2 ELSE resp1 END, fin);
                t := fin;
            END LOOP;

            IF NOT abierta THEN
                UPDATE solicitudes_tramite SET estado = 'FINALIZADA', paso_actual = NULL, plazo_vence = NULL, fecha_finalizacion = t,
                       resultado = CASE WHEN i % 5 = 0 THEN 'DENEGADO' ELSE 'APROBADO' END
                 WHERE id = sid;
                INSERT INTO eventos_solicitud (solicitud_id, tipo_evento, estado_anterior, estado_nuevo, detalle, visible_ciudadano, actor_tipo, actor, fecha_hora)
                VALUES (sid, 'FINALIZACION', 'EN_TRAMITE', 'FINALIZADA',
                        'Trámite finalizado: ' || CASE WHEN i % 5 = 0 THEN 'denegado.' ELSE 'aprobado.' END, true, 'FUNCIONARIO',
                        (SELECT nombre_completo || ' (' || username || ')' FROM usuarios WHERE id = CASE WHEN i % 2 = 0 THEN resp2 ELSE resp1 END), t);
            END IF;
        END LOOP;
    END LOOP;
END $$
@@

-- ── La bitácora de las solicitudes no se modifica (como en producción, V30) ─────────
CREATE OR REPLACE FUNCTION fn_bitacora_inmutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'La bitácora % no se puede modificar, borrar ni vaciar', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql
@@
CREATE TRIGGER trg_eventos_solicitud_inmutable BEFORE UPDATE OR DELETE ON eventos_solicitud FOR EACH ROW EXECUTE FUNCTION fn_bitacora_inmutable()
@@
