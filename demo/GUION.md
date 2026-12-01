# Guion de la demostración (20 minutos)

La idea que se vende: **una sola herramienta, propia y web, para todos los documentos y expedientes de la
Municipalidad, con trámites desde casa para el contribuyente y control real para la gestión.**

Antes de empezar: la demo levantada (README), dos pestañas del navegador (una para el contribuyente y otra,
en ventana privada, para los funcionarios) y los PDF de `pdf-de-ejemplo/` a mano.

---

## 1. El punto de partida (2 min, sin pantalla o con una diapositiva)

Hoy conviven tres sistemas que no se hablan:

| | Qué hace | Problema |
|---|---|---|
| SSE | Expedientes de papel | PowerBuilder de escritorio, sin código fuente ni soporte |
| GEO Expedientes | Trámites con recorrido fijo | Sin código fuente ni contrato, versión discontinuada |
| Gestión Documental | Documentos internos | Propio, moderno, pero solo para documentos internos |

Datos reales de GEO (relevados el 30/11/2026), para ilustrar:

- Unos 40.000 expedientes por año; una licencia de conducir tarda unos **118 días** en promedio.
- **Los plazos no se controlan:** ninguna tarea figura como vencida en 3 años, aunque hay pasos de cientos de días.
- **No distingue aprobado de denegado:** casi todo se cierra como "finiquitado".
- 1,5 TB de archivos guardados dentro de la base de datos.

> "No es un problema de la gente: es que las herramientas no ayudan."

## 2. El contribuyente, desde su casa (5 min) — pestaña del contribuyente

1. Abrir `/portal`. Mostrar los tres trámites, con su costo.
2. **Ingresar con Identidad Electrónica** → pantalla de simulación (explicar: en producción es la del MITIC, sin
   contraseñas nuevas) → cédula y nombre cualquiera.
3. Elegir **Informe de uso de suelo**. Mostrar a la derecha "Cómo sigue": los pasos y sus plazos, antes de empezar.
4. Completar los datos (las ayudas debajo de cada campo), adjuntar `titulo-de-propiedad.pdf` y
   `croquis-de-ubicacion.pdf`, aceptar la declaración jurada y **Presentar**.
5. **Pagar en línea** → pasarela simulada → Pagar. La solicitud pasa a verificación.
6. Mostrar el detalle: estado, historial, el recorrido con el paso actual y la **fecha estimada de culminación**,
   según plazos y según lo que tardan de verdad los trámites.

> "El contribuyente sabe dónde está su trámite y cuándo termina, sin ir a preguntar."

## 3. La oficina (5 min) — pestaña de funcionarios

1. Ingresar como `tecnico`. Menú **Trámites del portal** → bandeja "Por admitir" con la solicitud recién presentada.
2. Abrir la solicitud: datos, documentos (se abren en el navegador) y la huella de lo presentado.
3. **Observar**: "El croquis no muestra el número de casa". Volver a la pestaña del contribuyente: ve la observación,
   **corrige el dato** y responde. Mostrar que el historial guarda el valor anterior y el nuevo.
4. De vuelta como `tecnico`: **Admitir**. Recibe un número de expediente de la misma numeración que los de papel.
5. **Cargar el informe**: `informe-tecnico.pdf`, propone APROBADO, un resumen. Señalar que el técnico **no puede
   aprobar su propio informe**.
6. Salir e ingresar como `jefe`: **Aprobar**. Se emite el documento con **código de verificación y QR**.

> "Cada paso queda registrado con nombre, fecha y motivo, y nadie aprueba lo que él mismo propuso."

## 4. El resultado y la verificación (2 min)

1. En la pestaña del contribuyente: **Descargar el documento**. Mostrar la franja al pie con el expediente,
   el código y el QR.
2. Escanear el QR con un celular (o abrir `/verificar` y escribir el código, incluso en minúsculas): "Documento
   auténtico", con su huella. Cualquiera (un banco, una escribanía) puede verificarlo sin llamar a la Municipalidad.

## 5. La gestión (4 min)

1. Como `jefe`: menú **Tablero de trámites**.
   - Iniciadas contra culminadas, abiertas y **vencidas hoy**.
   - **Dónde están las solicitudes abiertas**: quién las tiene y la más antigua.
   - **Tiempo de cada paso** contra su plazo, en rojo lo que no se cumple. El tiempo que se esperó al contribuyente
     se cuenta aparte: no es demora de la oficina.
   - **Decisiones del período**: quién propuso, quién decidió y por qué.
2. Ingresar como `auditora`: no puede tramitar, pero ve las **decisiones por funcionario**, con tasas y comparación
   con el área, sin ranking. Exportar a CSV. Explicar que cada consulta y exportación queda registrada.

> "Con estos datos se discuten los procesos con números, no con impresiones."

## 6. Cierre (2 min)

- **Lo que ya está:** la herramienta funciona de punta a punta; mapear un trámite nuevo es cargar sus pasos,
  no programar.
- **Lo que falta para producción:** identidad electrónica del MITIC, pasarela de pago, dictamen de la DAJ,
  avisos por correo y la infraestructura (servidores, almacenamiento y respaldos).
- **El camino:** un trámite piloto real (uso de suelo con la DPU), después reemplazar el SSE y migrar GEO trámite
  por trámite, de mayor a menor volumen.

---

## Preguntas que suelen aparecer

| Pregunta | Respuesta corta |
|---|---|
| ¿Es seguro? | Cada acción queda en bitácoras inmutables, con huella encadenada; el portal está separado del sistema interno; los PDF se validan (sin código ejecutable). |
| ¿Y la firma digital? | Hoy: código de verificación y QR, verificable por cualquiera. Para resoluciones que otorgan derechos, firma cualificada de las autoridades más adelante. |
| ¿Cuánto cuesta? | Todo es software libre, sin licencias: el costo está en el hardware y en el equipo. |
| ¿Quién mantiene la herramienta? | El equipo de TIC de la Municipalidad: código propio, documentado y con pruebas automáticas. |
| ¿Qué pasa con lo que hay en GEO? | Queda como histórico de solo consulta; los trámites nuevos van a la herramienta, de a uno. |
| ¿Los funcionarios van a ser vigilados? | El resumen por persona lo ve solo el rol de auditoría, cada consulta queda registrada, y sirve para revisar casos, no para sancionar. Lo regula una resolución. |
