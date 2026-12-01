# Demostración de Gestión Documental

La herramienta completa con **datos inventados**, para mostrarla: portal del contribuyente, trámites mapeados,
mesa virtual, emisión con código QR, tablero de métricas y decisiones por funcionario.

- **Siempre empieza igual:** cada arranque borra la base y vuelve a cargar los datos de `datos-demo.sql`
  (organigrama, usuarios, 3 trámites y unos 90 días de historia relativa a la fecha del arranque).
- **Identidad electrónica y pagos simulados.** En la herramienta real, el ingreso lo hace la identidad electrónica
  del MITIC y el cobro la pasarela de pago; acá son pantallas de simulación marcadas como tales.
- **Nunca con una base real:** el perfil `demo` se niega a arrancar si la base no se llama con "demo"
  (`GuardaDemo`).

El guion de la presentación está en [GUION.md](GUION.md).

## Cómo levantarla

### Con Docker (en el servidor de desarrollo o cualquier equipo con Docker)

```bash
cd demo
docker compose -f docker-compose.demo.yml up --build
```

Queda en `http://localhost:8080/portal` (contribuyente) y `http://localhost:8080` (funcionarios).
Para otro puerto: `DEMO_PUERTO=8090`. Si se presenta desde otro equipo, definir `DEMO_URL_PUBLICA` con la dirección
que verán los asistentes: es la que lleva el QR de los documentos emitidos.

### Con Java 25 y un PostgreSQL

1. Crear una base vacía cuyo nombre contenga "demo": `CREATE DATABASE gestion_documental_demo;`
2. Desde la raíz del proyecto:

```bash
./mvnw -q -DskipTests package
java -jar target/gestion-documental-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=demo --spring.config.additional-location=file:demo/ \
  --DEMO_DB_URL=jdbc:postgresql://localhost:5432/gestion_documental_demo \
  --DEMO_DB_USUARIO=postgres --DEMO_DB_CLAVE=<clave>
```

Los PDF quedan en `./demo-archivos` (se puede borrar).

## Usuarios

Contraseña de todos: **`Demo12345x`** (solo existe en esta demostración).

| Usuario | Quién es | Qué puede hacer |
|---|---|---|
| `tecnico` | Diego Ortiz, técnico de Ordenamiento Urbano | Recibe el informe de uso de suelo: admite, observa, carga el informe |
| `jefe` | Ana Giménez, jefa de Ordenamiento Urbano | Aprueba o devuelve informes de uso de suelo; ve el tablero |
| `jefe2` | Marcos Villalba, otro jefe de la misma unidad | Igual que `jefe` (sirve para comparar en el tablero) |
| `mesa` | Lucía Benítez, Mesa Central de Entradas | Recibe el cierre de patente; atiende en ventanilla a quien se presenta en persona |
| `analista` | Sofía Rojas, Recaudaciones | Carga los informes del cierre de patente y del certificado tributario |
| `jefe_rec` | Raúl Cáceres, jefe de Recaudaciones | Los aprueba |
| `auditora` | Elena Duarte, auditora de trámites | Solo la auditoría (`/auditoria`): actividad de cada usuario, bitácora de trámites, inicios de sesión, cambios de configuración y decisiones por funcionario. No tramita |
| `configurador` | Carla Núñez, configuradora de trámites | Crea trámites, arma su recorrido, documentos y formulario, y los envía a revisión (`/tramites/configuracion`). No tramita |
| `configurador2` | Pedro Acuña, otro configurador | Revisa y publica lo que armó `configurador` (nadie publica lo que él mismo envió) |

El contribuyente entra por `/portal` → **Ingresar con Identidad Electrónica** con cualquier cédula y nombre.

## Trámites cargados (recorridos tomados de GEO Expedientes)

| Trámite | GEO | Recibe | Pasos | Tasa (demo) |
|---|---|---|---|---|
| Informe de uso de suelo para licencia y patente comercial | 9/8/14 | Unidad de Ordenamiento Urbano | 1 | 25.000 Gs. |
| Cierre de patente comercial | 1/1/4 | Mesa Central de Entradas | 1 | sin costo |
| Certificado de cumplimiento tributario del inmueble | 1/1/21 | Atención al Contribuyente | 4 | 50.000 Gs. |

## PDF para usar durante la demostración

En `pdf-de-ejemplo/`: un título de propiedad y un croquis (requisitos del contribuyente) y un informe técnico
(lo que carga el técnico). Son ejemplos sin validez.
