# Piloto: trámites mapeados y portal del contribuyente

Estado: **construido, probado en una base local** (rama `feature/piloto-portal-tramites`, migración V30).
Falta aplicarlo en la base de pruebas y los pendientes externos del §6. Primer trámite:
**Informe de uso de suelo para licencia y patente comercial** (en GEO: 9/8/14).

Recorrido verificado de punta a punta (30/11/2026, PostgreSQL local, `ddl-auto=validate`): ingreso con identidad
simulada → presentación con validación de requisitos y PDF → pago simulado → admisión con expediente
`DPU-2026-000001` → informe del técnico → el técnico no puede aprobarlo → aprobación del responsable → PDF
emitido con QR legible → verificación pública. Otro contribuyente recibe 404 sobre una solicitud ajena; la
bitácora rechaza modificaciones y la base rechaza que apruebe quien cargó el informe.

**Formato del informe**: la marca de emisión ocupa los últimos ~3 cm de cada página. Las plantillas de los
informes deben dejar ese espacio libre.

## 1. Objetivo

Gestión Documental pasa a ser la herramienta única de la Municipalidad para:

| Hoy | En Gestión Documental |
|---|---|
| Documentos internos (este sistema) | Igual que hoy |
| SSE (expedientes, circulación libre) | Expedientes que circulan por el canal (etapa siguiente) |
| GEO Expedientes (recorridos fijos) | **Trámites mapeados**: tipo de trámite con pasos ordenados |
| — | **Portal del contribuyente**: iniciar, pagar, corregir y seguir el trámite desde casa |

El piloto construye los trámites mapeados y el portal con un solo trámite, de punta a punta.
Lo que se aprenda se reutiliza para el resto: cambia la plantilla de pasos y los requisitos,
no el código.

Análisis de GEO que respalda el modelo: `simeac-sse/docs/geo-recorridos.md`. En síntesis:
los recorridos reales son lineales (oficina configurada > 99,9%), con retrocesos y cierres
anticipados, y la mayor demora es la espera del contribuyente. No hace falta un motor BPMN.

## 2. Modelo

```
tipos_tramite ──< pasos_tramite        (oficina, plazo en días hábiles, documento que produce)
      │ ├──< requisitos_tramite        (PDF que el contribuyente adjunta)
      │ └──< campos_tramite            (datos del formulario)
      │
ciudadanos ──< solicitudes_tramite ──< adjuntos_solicitud
                     ├──< datos_solicitud
                     ├──< pagos_solicitud
                     ├──< informes_tramite      (lo que produce cada paso, con aprobación)
                     ├──< documentos_emitidos   (resultado con código de verificación)
                     └──< eventos_solicitud     (bitácora inmutable)
```

### Estados de la solicitud

| Estado | Significa | Quién actúa |
|---|---|---|
| `PENDIENTE_PAGO` | Presentada, falta pagar la tasa | Contribuyente |
| `PRESENTADA` | En la mesa virtual, esperando la verificación de requisitos | Mesa virtual |
| `OBSERVADA` | Esperando al contribuyente: corregir o completar. **Suspende el plazo** (reemplaza las "casillas de espera" de GEO) | Contribuyente |
| `EN_TRAMITE` | Admitida, con número de expediente, en el paso `paso_actual` | Oficina del paso |
| `FINALIZADA` | Con resultado `APROBADO` o `DENEGADO` y documento emitido | — |
| `RECHAZADA` | No admitida en la mesa (requisitos), con motivo | — |
| `DESISTIDA` | El contribuyente desistió | — |

GEO no distingue aprobado de denegado (usa "finiquitado" para todo); aquí el resultado es
obligatorio al finalizar.

### Reglas

- El número de solicitud (`SOL-AAAA-NNNNNN`) se da al presentar. El **número de expediente**
  se da al admitir y sale de la **misma serie CUTI** de la cabecera de la mesa virtual
  (`series_cuti`): un expediente del portal y uno de papel nunca repiten número.
- Cada paso lo trabaja la oficina configurada. Un técnico (`REGISTRAR_ACTUACION` en el ámbito
  de esa oficina) carga el informe en PDF con el resultado propuesto; lo aprueba un
  `RESPONSABLE` de esa oficina, **que no puede ser quien lo cargó** (lo garantiza la base).
- Al aprobar el último paso se emite el documento: el PDF aprobado con una marca en cada
  página con el número de expediente, el **código de verificación** y un **código QR**.
- Verificación pública (`/verificar/{código}`): cualquiera comprueba que el documento existe,
  quién lo emitió y su huella SHA-256, y descarga el original.
- Plazos en días hábiles (feriados de la tabla `feriados`). La observación suspende el plazo
  y da al contribuyente `dias_observacion` días hábiles para responder.
- Al responder una observación, el contribuyente puede reemplazar documentos y **corregir los datos del
  formulario**. Cambia el valor vigente; la bitácora guarda cada dato con su valor anterior y el nuevo. Un dato
  obligatorio no se puede vaciar. La huella de la presentación no cambia: identifica lo presentado
  originalmente, y las correcciones quedan en la bitácora.
- Retroceso: el responsable puede devolver el expediente al paso anterior, con motivo.
- Todo queda en `eventos_solicitud`, inmutable por trigger. Lo que ve el contribuyente es un
  subconjunto (`visible_ciudadano`).

## 3. Portal

- Rutas `/portal/**`, con su **propia cadena de seguridad** y su propio contexto en la sesión:
  una sesión de contribuyente no abre el sistema interno, y al revés.
- **Identidad**: `app.portal.identidad`
  - `ninguna` (por defecto): el portal muestra el catálogo pero no permite ingresar.
  - `simulada`: formulario de prueba (cédula y nombre). Muestra una franja "IDENTIDAD
    SIMULADA" en todas las páginas. **Nunca en producción.**
  - `mitic`: **pendiente**. Falta la documentación técnica de la integración con la identidad
    electrónica del MITIC (protocolo, datos que devuelve, nivel de verificación, firma
    electrónica no cualificada).
- **Pago**: `app.portal.pago`
  - `ninguno` (por defecto): los trámites con tasa no se pueden presentar por el portal.
  - `simulado`: pasarela de prueba.
  - Pasarela real: **pendiente** de su documentación (proveedor, cómo se genera el monto,
    cómo confirma el pago).
- Adjuntos: solo PDF, con las mismas validaciones del sistema (tamaño, firma, `%%EOF`, sin
  JavaScript). Límite de solicitudes por día por contribuyente (`app.portal.max-solicitudes-dia`).

## 4. Interno

- `/tramites`: bandeja de la mesa virtual y de los pasos, según el ámbito del usuario
  (asignaciones vigentes). Vencidos en rojo.
- `/tramites/{id}`: detalle, adjuntos, bitácora y acciones: admitir, observar, rechazar,
  cargar informe, aprobar, devolver informe, retroceder.

## 4 bis. Tablero y estimación (§7 de las métricas)

`/tramites/metricas` (mismo ámbito que la bandeja). Período elegible, por defecto los últimos 90 días.

| Indicador | Definición |
|---|---|
| Iniciadas | Presentadas en el período |
| Culminadas | Cerradas en el período (aprobadas, denegadas, no admitidas, desistidas), aunque se hayan iniciado antes |
| Abiertas y vencidas | Foto de hoy, sin importar el período |
| Mediana en la Municipalidad | Días hábiles de la presentación a la finalización, menos los que se esperó al contribuyente |
| Espera del contribuyente | Promedio de días hábiles entre cada observación y su respuesta, y cuántas solicitudes se observaron |
| Dónde están las abiertas | Quién la tiene hoy (mesa, oficina del paso o contribuyente), cuántas, vencidas, antigüedad promedio y la más antigua |
| Tiempo de cada paso | Desde que el paso empieza (admisión o aprobación del anterior) hasta que se aprueba su informe, sin la espera del contribuyente; mediana, máximo y porcentaje dentro del plazo |

**Fecha estimada de culminación** (portal y detalle interno), solo para solicitudes presentadas o en trámite:

- *Según plazos*: el vencimiento del paso en curso más los días hábiles de los pasos que faltan.
- *Según tiempos reales*: la mediana de cada paso en los últimos 180 días, cuando hay al menos 3 casos; si no, ese paso
  se cuenta con su plazo. Si ningún paso tiene casos suficientes, no se muestra.
- Observada o pendiente de pago: no hay estimación, depende del contribuyente.

### Decisiones y datos sensibles

**Decisiones del período** (todos los que ven el tablero, en su ámbito): cada trámite cerrado con fecha, resultado
(aprobado, denegado, no admitido, desistido por el contribuyente, archivado sin respuesta), quién **propuso** (cargó el
informe), quién **decidió** (lo aprobó, no admitió la solicitud o la archivó) y el **motivo**. Filtros por resultado,
funcionario y trámite. **Sin datos del contribuyente**: si desistió, figura como "El contribuyente".

**Decisiones por funcionario** (dato sensible): solo con el rol **AUDITOR** (V31), que da `VER_DECISIONES` y nada más:
no tramita ni entra a la bandeja. Como toda asignación, la aprueba otro administrador, y la cuenta queda como sensible
(su contraseña se restablece con segunda firma).

- Cada consulta del resumen y cada exportación a CSV quedan en la auditoría del sistema (`CONSULTA_DECISIONES_POR_FUNCIONARIO`,
  `EXPORTACION_DECISIONES`), con período y filtros.
- Tasas con su volumen ("4 de 11, 36 %") y la proporción del área; orden alfabético, sin ranking.
- **Atípico** = al menos 5 decisiones y una proporción negativa del doble de la del área y 20 puntos por encima. Señala
  casos para revisar, no una falta: quien atiende la mesa, por ejemplo, solo decide no admisiones.
- Pendiente institucional: una resolución que diga qué se mide, para qué, quién lo ve y cuánto se guarda (revisión de la
  DAJ), y avisar a los funcionarios antes de activarlo.

El tablero carga en memoria las solicitudes del ámbito que se movieron en el período (como máximo 3 años). Alcanza
para el piloto; con el volumen de GEO (unos 40.000 expedientes por año) conviene pasar los cálculos a consultas SQL
agregadas.

## 5. Configuración del trámite piloto (V30)

Cargada por la migración, **a confirmar con la DPU**:

| | Valor provisorio |
|---|---|
| Mesa virtual | `DPU-D03-U01` Unidad de Ordenamiento Urbano (en GEO, "DPU-ORDENAMIENTO URBANO") |
| Paso 1 | Informe técnico de uso de suelo, en `DPU-D03-U01`, 2 días hábiles, emite el resultado |
| Requisitos | Documento del inmueble (título o constancia catastral) y plano o croquis de ubicación |
| Datos | Cuenta corriente catastral, dirección del inmueble, actividad comercial prevista |
| Tasa | Sin tasa (no se sabe si se cobra) |
| Publicado en el portal | No: se publica cuando la DPU confirme |

## 5 bis. Parametrización, ventanilla, consultas y auditoría (V32)

Capturas del recorrido completo en [capturas/](capturas/README.md).

**Crear y mapear trámites sin base de datos.** El rol `CONFIGURADOR` arma el trámite desde
`/tramites/configuracion`: datos generales (nombre, descripción, mesa virtual, tasa, plazos,
referencia GEO), recorrido (pasos en orden, oficina, plazo en días hábiles, documento que emite),
documentos que adjunta el contribuyente y datos del formulario. El editor avisa qué falta para
publicar (sin pasos, sin oficina receptora, sin nada que pedir) y qué conviene revisar (un paso en
una oficina sin personal asignado). Vista previa: el formulario tal como lo verá el contribuyente.

**Versiones y cuatro ojos.** Borrador → en revisión → publicado → retirado. Quien envió la versión a
revisión no puede publicarla: lo hace otro configurador (verificado en la base, en el servicio y en
la pantalla). Para cambiar un trámite publicado se crea una versión nueva; al publicarla, la anterior
queda retirada y las solicitudes en curso terminan con la versión con la que empezaron. Cada cambio
queda en la auditoría del sistema.

**Ventanilla.** Quien atiende la mesa receptora carga la solicitud de una persona que se presenta,
con la cédula verificada a la vista y el recibo de caja si hay tasa. Queda con origen `PRESENCIAL`,
registrada a nombre del funcionario, y la persona la sigue en el portal.

**Consultas entre oficinas.** Desvío con retorno: la oficina del paso pregunta a otra dependencia y
el expediente no cambia de paso. Mientras haya una consulta sin responder no se aprueba el informe.
Pregunta y respuesta quedan en la bitácora (internas, no las ve el contribuyente).

**Avisos.** Cada evento visible (recibida, admitida, observada, finalizada…) genera un aviso en
`/portal/avisos` y, si la persona dejó correo, un correo con reintentos.

**Auditoría de trámites y de usuarios.** Solo el rol `AUDITOR`, solo lectura:

| Pestaña | Qué muestra |
|---|---|
| Actividad de usuarios | Todo lo que hizo una persona en un período: inicios de sesión (también fallidos), trámites, expedientes y administración. La consulta queda registrada |
| Bitácora de trámites | Eventos de todas las solicitudes, con filtros y exportación CSV (registrada). El detalle de cada solicitud muestra la bitácora completa, informes con su huella y consultas |
| Inicios de sesión | Sistema interno y portal, exitosos y fallidos, con IP y navegador (tabla inmutable) |
| Cambios de configuración | Quién creó, modificó, envió a revisión, publicó o retiró cada trámite, y quién consultó datos sensibles |

**Seguridad aplicada.** Menor privilegio (configurar, tramitar y auditar son roles distintos; el
configurador y el auditor no tramitan); separación de funciones en la publicación y en la aprobación
de informes; CSRF en todos los envíos; CSP sin JavaScript en línea; sesiones separadas entre portal
e interno; bitácoras inmutables con disparadores; registro de inicios fallidos; validación de PDF y
tamaño en las cargas; las cuentas `CONFIGURADOR` y `AUDITOR` son sensibles (restablecer su contraseña
requiere segunda firma).

## 6. Pendientes externos

1. **DAJ**: validez de la solicitud web con identidad MITIC y declaración jurada; validez del
   informe emitido con código de verificación y sin firma cualificada; notificación electrónica.
2. **MITIC**: documentación de la integración (identidad y firma electrónica no cualificada).
3. **Pasarela de pago**: proveedor y documentación.
4. **DPU**: requisitos, datos, tasa, oficina de recepción y plazo reales del trámite.
5. **Infraestructura**: el portal se publica a internet en una instancia aparte de la interna
   (misma aplicación, solo las rutas `/portal` y `/verificar` expuestas por el proxy).
