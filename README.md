# RutaExpress

Sistema de envíos con:
- un frontend React autenticado con Azure AD (MSAL);
- un BFF en Spring Boot que valida el JWT;
- 7 microservicios Spring Boot, que con el BFF suman **8 servicios**.

La mensajería asíncrona usa un **clúster RabbitMQ de 2 nodos** (comandos) y un **clúster Apache Kafka con 3 Zookeeper y 3 brokers** (eventos, auditoría y reportes).

```
React (MSAL) ──JWT──▶ ms-rutaexpress-bff :8080   (valida el JWT y los roles; agrega X-Actor-* desde el token)
                          ├──▶ catalog        :8081 ──▶ MySQL catalog_db
                          │       └─ AuditEvent ──────────────▶ Kafka audit.timeline
                          ├──▶ shipments      :8082 ──▶ MySQL catalog_db
                          │       ├─ comandos ──▶ RabbitMQ (rabbit1 + rabbit2) ──▶ notifications :8083
                          │       ├─ ShipmentEvent ───────────▶ Kafka shipments.events
                          │       └─ AuditEvent ──────────────▶ Kafka audit.timeline
                          ├──▶ notifications  :8083   (consumidor RabbitMQ: email, bodega, etiqueta, DLQ)
                          ├──▶ rabbit-admin   :8084 ──▶ RabbitMQ (colas, exchanges, bindings)
                          ├──▶ kafka-admin    :8085 ──▶ Kafka (aprovisiona tópicos, administra tópicos y consumer groups)
                          ├──▶ audit          :8087 ◀── Kafka audit.timeline + shipments.events  (group audit-service)
                          └──▶ report         :8088 ◀── Kafka shipments.events                   (group report-service)

Kafka-UI :8086 · RabbitMQ Management :15672 / :15673
```

## Estructura

| Carpeta / archivo | Contenido |
|---|---|
| `frontend-rutaexpress/` | React con `@azure/msal-react` y `react-router-dom`. Pantallas por rol: catálogo, envíos, mis envíos, `/reports` y `/audit`. |
| `ms-rutaexpress-bff/` | Backend-For-Frontend: resource server OAuth2, proxy a los microservicios e identidad del actor (`X-Actor-*`). |
| `ms-rutaexpress-catalog/` | CRUD de servicios de envío (JPA + MySQL). **Productor** Kafka: `AuditEvent` en `audit.timeline`. |
| `ms-rutaexpress-shipments/` | CRUD de envíos con máquina de estados. **Productor** RabbitMQ (comandos) y Kafka (`shipments.events` y `audit.timeline`). |
| `ms-rutaexpress-notifications/` | **Consumidor** RabbitMQ (email, bodega, etiqueta y DLQ, con ACK manual) y API de notificaciones y métricas de mensajería. |
| `ms-rutaexpress-rabbit-admin/` | API REST para crear y eliminar colas, exchanges y bindings. |
| `ms-rutaexpress-kafka-admin/` | Aprovisionamiento declarativo de tópicos y API REST de tópicos, particiones, configs y consumer groups (lag, eliminar, reset de offsets). |
| `ms-rutaexpress-audit/` | **Consumidor** Kafka (group `audit-service`). Guarda la línea de tiempo de auditoría y la expone en una API de solo lectura (esquema `rutaexpress_audit`). |
| `ms-rutaexpress-report/` | **Consumidor** Kafka (group `report-service`). Calcula KPIs de envíos y expone una API de solo lectura (esquema `rutaexpress_report`). |
| `docker-compose.yml` | Apps: MySQL, `mysql-init` (esquemas extra) y los 8 servicios. |
| `infra/kafka/compose.yml` | Zookeeper x3, 3 brokers y Kafka-UI. |
| `infra/mq/compose.yml` | Clúster RabbitMQ (`rabbit1`, `rabbit2`) y la política HA (`rabbit-init`). |
| `infra/mq/*.sh` | Unión de `rabbit2` al clúster y política `ha-q`. |
| `infra/mysql/init-schemas.sql` | Crea `rutaexpress_audit` y `rutaexpress_report` (idempotente). |
| `start-all.ps1` / `stop-all.ps1` | Levantan y bajan todo en orden (red, MQ, Kafka, apps). |
| `docker-compose.aws.yml` | Despliegue en EC2 (Amazon RDS y RabbitMQ en la misma EC2; sin Kafka). |
| `docs/` | Notas de cada fase de la migración a Kafka (fases 2 y 4). |

Todos los compose comparten la red externa **`rutaexpress-net`**, que crea `start-all.ps1`.

## Seguridad

- **Azure AD App roles**: `Admin`, `Operador`, `Cliente` y `Auditor`. El scope expuesto es `access_as_user`.
  Para crear el rol `Auditor`: App Registration → *App roles* → *Create app role*. Usa display name y value `Auditor` y *Allowed member types* = *Users/Groups*. Después asígnalo en *Enterprise applications* → *Users and groups*.
- **BFF** (`AccessRules`):

  | Operación | Admin | Operador | Auditor | Cliente |
  |---|:-:|:-:|:-:|:-:|
  | GET catálogo y envíos (el Cliente solo ve los suyos) | ✔ | ✔ | ✔ | ✔ |
  | POST envío (solicitar) | ✔ | ✔ | | ✔ |
  | POST / PUT catálogo, PUT estado de envío | ✔ | ✔ | | |
  | DELETE | ✔ | | | |
  | `GET /api/messaging/metrics` (tasa de DLQ) | ✔ | ✔ | | |
  | `GET /api/audit/**` (auditoría, solo lectura) | ✔ | | ✔ | |
  | `GET /api/report/**` (KPIs, solo lectura) | ✔ | | | |
  | `/api/admin/rabbit/**`, `/api/admin/kafka/**` | ✔ | | | |
  | `GET /api/notifications/me`, `PUT /api/notifications/{id}/leida` (solo las propias) | ✔ | ✔ | ✔ | ✔ |

  Respuestas de error:
  - `401`: token ausente, inválido, expirado o con audience incorrecta.
  - `403`: el usuario no tiene el rol o el scope requerido.
  - `405`: escritura sobre una API de solo lectura (`/api/audit`, `/api/report`).
  - `503`: el microservicio no responde.

  `GET /api/me` devuelve los roles, scopes y authorities que el BFF extrajo del token.

  Solo `Admin` y `Operador` ven todos los envíos. Cualquier otro usuario ve y crea únicamente envíos a su nombre: el BFF toma el email del token y lo usa para filtrar `GET /api/shipments`, para forzar `clienteEmail` en `POST /api/shipments` y para responder `404` ante un envío ajeno.
- **Identidad del actor**: el BFF agrega estos headers en cada llamada a shipments y catalog (`ActorHeadersFilter`, un único `ExchangeFilterFunction`):

  | Header | Origen |
  |---|---|
  | `X-Actor-Id` | `oid`, o `sub` si no existe |
  | `X-Actor-Email` | `preferred_username`, `upn` o `email` |
  | `X-Actor-Role` | primer valor de la claim `roles` |
  | `X-Origin-Ip` | primer valor de `X-Forwarded-For`, o la IP remota |

  Antes de agregarlos **borra** cualquier `X-Actor-*` o `X-Origin-Ip` entrante, así que nadie puede falsificar su identidad. Shipments y catalog la copian en cada `AuditEvent`.
- **Frontend**: lee `roles` y `scp` de los claims del token.
  - `Admin` y `Operador` ven las pestañas Catálogo, Envíos y "Mi sesión".
  - `Admin` ve además los enlaces **Reportes** (`/reports`) y **Auditoría** (`/audit`).
  - `Auditor` entra directo a `/audit` y solo ve ese enlace.
  - El resto de los usuarios ve **"Mis envíos"** y la campana de avisos.

## Mensajería (RabbitMQ)

Los nombres de colas, exchanges y routing keys estan centralizados en el
`application.yml` de cada servicio (`app.messaging.*`) y los beans se declaran
en una clase de configuracion por servicio (`RabbitProducerConfig`,
`RabbitMessagingConfig`).

### Topologia (6 colas: 3 flujos + 3 DLQ)

Exchanges: `cmd.direct` (direct), `cmd.topic` (topic) y `cmd.dead.dlx` (direct, para DLQ).

| Cola principal | Proposito | DLQ | Binding direct | Binding topic |
|---|---|---|---|---|
| `q.cmd.email` | Email al cliente (registrado, aceptado, en ruta, entregado, fallido, cancelado) | `q.cmd.email.dlq` | `email.send` | `email.*` |
| `q.cmd.warehouse` | Ticket de picking en bodega | `q.cmd.warehouse.dlq` | `warehouse.ticket` | `warehouse.#` |
| `q.cmd.label` | Guia de despacho / etiqueta | `q.cmd.label.dlq` | `label.gen` | `label.*` |

### Que publica shipments

| Hecho | Exchange | Routing key | Cola |
|---|---|---|---|
| Envio creado | `cmd.direct` | `email.send` | `q.cmd.email` |
| Envio creado | `cmd.direct` | `label.gen` | `q.cmd.label` |
| Cambio de estado | `cmd.topic` | `email.<estado>` (ej. `email.entregado`) | `q.cmd.email` |
| Cambio a `ACEPTADO` | `cmd.direct` | `warehouse.ticket` | `q.cmd.warehouse` |

La publicacion ocurre despues del commit y un fallo de RabbitMQ solo queda en
el log: la logica de envios no se ve afectada.

Estados del envio: `CREADO → ACEPTADO → EN_TRANSITO → ENTREGADO`, con
`EN_TRANSITO → FALLIDO → EN_TRANSITO` (reintento de entrega) y `CANCELADO`
desde cualquier estado no final. Al pasar a `FALLIDO` o `CANCELADO` se puede
enviar un `motivo` que se incluye en el aviso al cliente.

### Envelope comun

```json
{
  "type": "SHIPMENT_STATUS_CHANGED",
  "eventId": "6f1c...",            // unico por mensaje -> idempotencia
  "timestamp": "2026-10-30T15:04:05Z",
  "traceId": "a2b9...",            // comun a los mensajes de una misma operacion
  "correlationId": "shipment-7",   // comun a todos los mensajes de un envio
  "data": { "shipmentId": 7, "clienteEmail": "...", "estadoAnterior": "EN_TRANSITO", "estado": "FALLIDO", "motivo": "...", ... }
}
```

`eventId`, `correlationId`, `type` y `x-trace-id` tambien viajan como
propiedades AMQP (visibles en el panel de RabbitMQ).

### Confirmacion de mensajes (`acknowledge-mode: manual`)

| Situacion | Accion | Destino |
|---|---|---|
| Procesado | `basicAck` | se elimina |
| Duplicado (`eventId` ya procesado por ese consumidor) | `basicAck` sin reprocesar | se elimina |
| JSON invalido o datos faltantes | `basicReject(requeue=false)` | DLQ |
| Error recuperable con intentos disponibles | reenvio con `x-retry-count + 1` y `basicAck` | misma cola |
| Error recuperable tras 3 intentos | `basicNack(requeue=false)` | DLQ |
| Error inesperado | `basicNack(requeue=false)` | DLQ |

La idempotencia se guarda en la tabla `processed_messages` (consumidor + `eventId`).

### Como se entera el cliente

1. Cada mensaje de `q.cmd.email` envia el email y guarda una notificacion
   `ENVIADA` (tabla `notifications`).
2. Si el email no sale tras los reintentos, el mensaje llega a
   `q.cmd.email.dlq` y `DeadLetterListener` guarda la notificacion como
   `FALLIDA` (con el motivo): el cliente igual ve el cambio en la app.
3. El cliente consulta sus avisos con `GET /api/notifications/me` (el email
   sale de su token) y los marca como leidos con `PUT /api/notifications/{id}/leida`.
4. Toda DLQ queda registrada en `dead_letters`; `GET /api/messaging/metrics`
   devuelve por cola los procesados, los enviados a DLQ y la tasa de DLQ (%).

**Demo:** crear un envio cuyo cliente contenga `#fallo` provoca 3 reintentos
del email, su paso a `q.cmd.email.dlq` y una notificacion `FALLIDA` (la guia
de despacho se genera igual). Publicar un texto que no sea JSON desde el panel
de RabbitMQ provoca un REJECT directo a la DLQ.

### API del administrador (via BFF: `/api/admin/rabbit`, rol Admin)

| Metodo | Ruta | Cuerpo | Respuesta |
|---|---|---|---|
| POST | `/queues` | `{"name","durable?","deadLetterExchange?","deadLetterRoutingKey?","messageTtlMs?"}` | 201 / 400 / 409 |
| GET | `/queues/{name}` | | 200 / 404 |
| DELETE | `/queues/{name}` | | 204 / 404 |
| POST | `/exchanges` | `{"name","type":"direct\|topic\|fanout","durable?"}` | 201 / 400 / 409 |
| DELETE | `/exchanges/{name}` | | 204 |
| POST | `/bindings` | `{"exchange","queue","routingKey"}` | 201 / 400 / 404 |
| DELETE | `/bindings` | `{"exchange","queue","routingKey"}` | 204 |

Los nombres solo admiten letras, numeros, `.`, `-` y `_`, y no pueden empezar
con `amq.` (reservado). Toda la logica esta en `RabbitAdminService`.

### Clúster RabbitMQ (2 nodos)

`infra/mq/compose.yml` levanta `rabbit1` y `rabbit2` (imagen `rabbitmq:3.13-management`) con la misma Erlang cookie. Credenciales: `admin` / `admin123`.

| Nodo | AMQP | Management UI |
|---|---|---|
| `rabbit1` | `localhost:5672` | http://localhost:15672 |
| `rabbit2` | `localhost:5673` | http://localhost:15673 |

- **Unión al clúster**: `rabbit2` se une al arrancar con `infra/mq/join-cluster.sh` (`stop_app`, `reset`, `join_cluster rabbit@rabbit1`, `start_app`). Si ya es miembro del clúster, no hace nada.
- **Alta disponibilidad**: el contenedor `rabbit-init` aplica la política `ha-q` (`^q\.` → `ha-mode: all`, `ha-sync-mode: automatic`). Así, las 6 colas `q.cmd.*` quedan espejadas en los dos nodos.
- **Clientes**: los servicios se conectan con `spring.rabbitmq.addresses=rabbit1:5672,rabbit2:5672`. Si un nodo cae, se reconectan al otro. Fuera de Docker se usa `RABBITMQ_ADDRESSES=localhost:5672,localhost:5673`.

```powershell
docker exec rabbit1 rabbitmqctl cluster_status              # running_nodes: rabbit@rabbit1, rabbit@rabbit2
docker exec rabbit1 rabbitmqctl list_queues name policy synchronised_slave_pids
```

## Mensajería con Apache Kafka

Kafka funciona **en paralelo** a RabbitMQ, que sigue a cargo de los comandos (email, bodega, etiqueta). Kafka transporta los **hechos de negocio** y la **auditoría**, que leen consumidores independientes.

### Arquitectura

```
                 ┌──────────── infra/kafka/compose.yml ────────────┐
                 │  zookeeper-1:2181  zookeeper-2:2182  zookeeper-3:2183   (ensemble: 1 leader + 2 followers)
                 │  kafka-broker-1:9092  kafka-broker-2:9093  kafka-broker-3:9094
                 │  Kafka-UI :8086                                  │
                 └──────────────────────────────────────────────────┘
PRODUCTORES                      TÓPICOS                            CONSUMIDORES (group)
shipments ──ShipmentEvent──▶ shipments.events ──┬──▶ audit  (audit-service)  ──▶ shipments.events.audit.DLT
                                                └──▶ report (report-service) ──▶ shipments.events.report.DLT
shipments ──AuditEvent─────▶ audit.timeline ─────────▶ audit  (audit-service)  ──▶ audit.timeline.audit.DLT
catalog   ──AuditEvent─────▶ audit.timeline

kafka-admin :8085 ──▶ aprovisiona los tópicos al arrancar y administra tópicos y consumer groups
```

- **Zookeeper**: ensemble de 3 nodos (`ZOOKEEPER_SERVERS=zookeeper-1:2888:3888;...`). Los brokers se conectan a los tres (`KAFKA_ZOOKEEPER_CONNECT`).
- **Brokers**:
  - Auto-creación de tópicos desactivada.
  - `default.replication.factor=3` y `min.insync.replicas=2`.
  - `offsets.topic.replication.factor=3`.
  - `transaction.state.log.replication.factor=3` y `transaction.state.log.min.isr=2`.
- **Productores** (shipments y catalog): toda su configuración vive en una sola clase `KafkaConfig` por servicio.
  - Key con `StringSerializer` y value con `JsonSerializer`, **sin** header `__TypeId__`.
  - `acks=all` y `enable.idempotence=true`.
  - `retries=5`, `delivery.timeout.ms=30000`, `linger.ms=5`.
  - Un fallo de Kafka **nunca** rompe la operación ni el flujo RabbitMQ: queda en el log con el tópico, la key y el `eventId`.

### Tópicos (Caso 3)

Todos los aprovisiona `ms-rutaexpress-kafka-admin` al arrancar, con **3 particiones, RF 3 y `min.insync.replicas=2`**:

| Tópico | Key | cleanup.policy | Retención | Otras configs |
|---|---|---|---|---|
| `shipments.events` | `shipmentId` | `delete` | 5 días (`432000000` ms) | |
| `audit.timeline` | `eventId` | `compact,delete` | 21 días (`1814400000` ms) | `delete.retention.ms=86400000`, `min.cleanable.dirty.ratio=0.5` |
| `shipments.events.audit.DLT` | la del mensaje original | `delete` | 10 días (`864000000` ms) | |
| `shipments.events.report.DLT` | la del mensaje original | `delete` | 10 días | |
| `audit.timeline.audit.DLT` | la del mensaje original | `delete` | 10 días | |

El aprovisionamiento es idempotente: cada tópico queda como `CREADO`, `ACTUALIZADO` (solo las configs que difieren, nunca las particiones) u `OMITIDO`. **Nunca borra tópicos**: un tópico existente que no está declarado solo se informa en el log.

**Por qué `audit.timeline` usa `eventId` como key:**
- Cada entrada de auditoría es un hecho **único e inmutable**. Con `cleanup.policy=compact`, Kafka conserva el último mensaje **por key**. Si la key fuera `entityId`, la compactación dejaría solo la última acción de cada envío o servicio y **borraría la historia**.
- Con `eventId`, cada entrada tiene su propia key: la compactación solo elimina **reenvíos del mismo evento** (por ejemplo, reintentos del productor), y `delete` con 21 días acota el tamaño del log.
- La línea de tiempo no necesita el orden de Kafka, porque cada entrada trae su `timestamp` y audit la ordena por `occurredAt`. Además, `eventId` reparte la carga de forma pareja entre las 3 particiones.
- `shipments.events`, en cambio, sí usa `shipmentId`: los eventos de un envío deben llegar **en orden** a la misma partición.

### Consumer groups

| Group | Servicio | Tópicos | Hilos | DLT |
|---|---|---|---|---|
| `audit-service` | `ms-rutaexpress-audit` | `audit.timeline`, `shipments.events` | 3 por listener (6 miembros) | `audit.timeline.audit.DLT`, `shipments.events.audit.DLT` |
| `report-service` | `ms-rutaexpress-report` | `shipments.events` | 3 | `shipments.events.report.DLT` |

`audit-service` y `report-service` leen `shipments.events` como **lectores independientes**: cada grupo tiene sus propios offsets y recibe todos los mensajes.

Política común de los consumidores (`KafkaConsumerConfig`):
- **Deserialización**: `ErrorHandlingDeserializer` envuelve a `JsonDeserializer`, tipado con el DTO local (`VALUE_DEFAULT_TYPE`, `USE_TYPE_INFO_HEADERS=false`). Los campos desconocidos se ignoran.
- **Offsets**: `auto.offset.reset=earliest` y `enable.auto.commit=false` con **AckMode RECORD**. La concurrencia se configura con `app.kafka.consumer.concurrency`.
- **Validación**: el listener solo valida el DTO con jakarta validation y delega en el servicio de dominio. Si el evento no es válido lanza `InvalidEventException`, que **no se reintenta**.
- **Errores**: `DefaultErrorHandler` con `FixedBackOff(1000, 2)`. El `DeadLetterPublishingRecoverer` publica en `<tópico>.<consumidor>.DLT`, en la **misma partición** y con los headers `kafka_dlt-*`.
  - Un JSON roto llega a la DLT con sus bytes originales.
  - Cada envío a la DLT deja la línea `[KAFKA-DLT] topico=... particion=... offset=... key=... -> ... | causa: ...`.
- **Idempotencia**: audit usa un UNIQUE `(source, event_id)`; report usa la tabla `processed_event`. Un evento repetido se ignora con un log INFO.

### Contrato de los eventos

```json
// shipments.events (key "13")
{"type":"SHIPMENT_STATUS_CHANGED","eventId":"…","timestamp":"2026-12-02T22:06:10.519Z","traceId":"…",
 "correlationId":"shipment-13",
 "data":{"shipmentId":13,"status":"ACEPTADO","previousStatus":"CREADO","origin":"Santiago","destination":"Arica",
         "weightKg":3,"customerName":"…","customerEmail":"…","reason":null,"serviceId":6,"serviceName":"Carga Aerea"}}

// audit.timeline (key = eventId)
{"type":"SHIPMENT_STATUS_CHANGED","eventId":"…","timestamp":"…","traceId":"…","correlationId":"shipment-13",
 "data":{"entityType":"SHIPMENT","entityId":"13","action":"STATUS_CHANGE",
         "actorId":"<oid>","actorEmail":"ana@rutaexpress.cl","actorRole":"Admin",
         "origin":{"ip":"190.5.10.20","userAgent":"Mozilla/5.0 …","service":"ms-rutaexpress-shipments"},
         "details":{"before":{"status":"CREADO"},"after":{"status":"ACEPTADO"}}}}
```

Tipos de evento (`EventType`): `SHIPMENT_CREATED`, `SHIPMENT_STATUS_CHANGED`, `SERVICE_CREATED`, `SERVICE_UPDATED` y `SERVICE_DELETED`. Cada servicio tiene su propia copia de los DTO: el contrato es el JSON. Los envíos llevan un `serviceId` y un `serviceName` opcionales, que se eligen en el formulario de creación.

### Endpoints

**A través del BFF (`:8080`, con JWT):**

| Método y ruta | Rol | Servicio |
|---|---|---|
| `GET /api/audit/events?actor=&type=&entityType=&entityId=&source=&from=&to=&page=&size=` | Admin, Auditor | audit (paginado, `size` ≤ 100, del más reciente al más antiguo) |
| `GET /api/audit/events/{id}` | Admin, Auditor | audit |
| `GET /api/audit/shipments/{id}/timeline` | Admin, Auditor | audit (del más antiguo al más reciente) |
| `GET /api/report/kpis?range=last24h\|last7d\|last30d` | Admin | report: `shipmentsPerHour`, `averageLeadTimeSeconds`, `activeByStatus`, `totalShipments` |
| `GET /api/report/top-services?range=last7d&limit=5` | Admin | report: servicios más usados, agrupados por `serviceId` |
| `GET/POST/PUT/DELETE /api/admin/kafka/topics…`, `GET /api/admin/kafka/consumer-groups…` | Admin | kafka-admin |

**Directo a kafka-admin (`:8085`, red interna):**
- `GET/POST/DELETE /topics`, `PUT /topics/{n}/partitions`, `PUT /topics/{n}/config`.
- `GET /consumer-groups`, `GET /consumer-groups/{id}` (lag).
- `DELETE /consumer-groups/{id}` y `POST /consumer-groups/{id}/reset-offsets` con body `{"topic","to":"earliest|latest"}`. Ambos solo funcionan con el grupo vacío; si no, responden `409`.

### Pruebas de verificación

```powershell
# Zookeeper: exactamente 1 leader y 2 followers
foreach ($n in 1,2,3) { docker exec rutaexpress-zookeeper-$n bash -c "echo srvr | nc localhost 2181" | Select-String Mode }

# Tópicos: particiones, réplicas (ISR) y configs
docker exec rutaexpress-kafka-1 kafka-topics --bootstrap-server kafka-broker-1:29092 --describe --topic audit.timeline

# Consumer groups: lectores independientes de shipments.events y lag 0
curl.exe http://localhost:8085/consumer-groups/audit-service
curl.exe http://localhost:8085/consumer-groups/report-service

# Auditoría y reportes (directo a los servicios; desde el frontend van por el BFF con JWT)
curl.exe http://localhost:8087/api/audit/shipments/13/timeline
curl.exe "http://localhost:8087/api/audit/events?type=SHIPMENT_STATUS_CHANGED&size=5"
curl.exe "http://localhost:8088/api/report/kpis?range=last24h"
curl.exe "http://localhost:8088/api/report/top-services?range=last7d"

# DLT: en Kafka-UI (Topics → shipments.events → Produce Message) publicar "no-es-json".
# Aparece [KAFKA-DLT] en los logs de audit y report, y el mensaje queda en
# shipments.events.audit.DLT y en shipments.events.report.DLT (los dos grupos lo leen).
docker logs rutaexpress-report | Select-String KAFKA-DLT
```

Kafka-UI (http://localhost:8086) muestra el clúster `rutaexpress` con sus 3 brokers, los tópicos y, en *Consumers*, los grupos `audit-service` y `report-service`.

## Ejecutar en local

Requisitos: Docker Desktop (con unos 8 GB asignados) y Node.js.

```powershell
.\start-all.ps1 -Build   # crea la red rutaexpress-net y levanta infra/mq, luego infra/kafka,
                         # espera a que los 3 brokers y los 2 nodos de RabbitMQ estén sanos,
                         # y al final levanta las apps (docker-compose.yml)
.\stop-all.ps1           # baja todo en orden inverso, SIN borrar volúmenes

cd frontend-rutaexpress
copy .env.example .env   # completar con los datos de Azure
npm install
npm start                # http://localhost:3000
```

En Mac / Linux (sin PowerShell), los mismos pasos a mano. `--wait` espera a que los contenedores estén sanos antes de seguir:

```bash
docker network create rutaexpress-net
docker compose -f infra/mq/compose.yml up -d --wait
docker compose -f infra/kafka/compose.yml up -d --wait
docker compose up -d --build

cd frontend-rutaexpress
cp .env.example .env     # completar con los datos de Azure
npm install
npm start                # http://localhost:3000
```

Para bajar todo: `docker compose down`, luego `docker compose -f infra/kafka/compose.yml down` y `docker compose -f infra/mq/compose.yml down`.

| URL | Qué es |
|---|---|
| http://localhost:8080 | BFF (API para el frontend) |
| http://localhost:8086 | Kafka-UI |
| http://localhost:15672 / http://localhost:15673 | RabbitMQ Management (`admin` / `admin123`) |
| http://localhost:8087 / http://localhost:8088 | audit / report (directo, sin JWT; uso interno y pruebas) |

Para empezar de cero, borrando también los datos: `docker compose -f infra/kafka/compose.yml down -v` y lo mismo con `infra/mq/compose.yml` y `docker-compose.yml`.

## Desplegar en AWS (Learner Lab)

1. **EC2** Amazon Linux 2023, `t3.medium` (o `t3.small` con 2 GB de swap), security group con 22 y 8080
   abiertos y 15672 (panel de RabbitMQ) solo para "Mi IP", Elastic IP asociada.
2. **RDS** MySQL 8 `db.t3.micro` con "Connect to an EC2 compute resource" apuntando a la EC2
   (Enhanced monitoring y Performance Insights desactivados).
3. En la EC2:
   ```bash
   sudo dnf install -y docker git
   sudo systemctl enable --now docker
   sudo usermod -aG docker ec2-user   # salir y volver a conectarse
   mkdir -p ~/.docker/cli-plugins
   curl -SL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 -o ~/.docker/cli-plugins/docker-compose
   curl -SL https://github.com/docker/buildx/releases/download/v0.19.3/buildx-v0.19.3.linux-amd64 -o ~/.docker/cli-plugins/docker-buildx
   chmod +x ~/.docker/cli-plugins/*

   git clone <URL_DE_ESTE_REPO> rutaexpress && cd rutaexpress
   cp .env.aws.example .env && nano .env    # endpoint y clave de RDS, clave de RabbitMQ
   docker compose -f docker-compose.aws.yml up -d --build
   curl -i http://localhost:8080/api/me     # 401 = BFF arriba y protegido
   ```
4. **API Gateway (HTTP API)**: ruta `ANY /api/{proxy+}` → `http://<ELASTIC_IP>:8080/api/{proxy}`,
   JWT authorizer (issuer `https://login.microsoftonline.com/<TENANT_ID>/v2.0`, audience `<CLIENT_ID>`,
   scope `access_as_user`) y CORS para `http://localhost:3000`.
5. En `frontend-rutaexpress/.env`: `REACT_APP_BFF_URL=<Invoke URL del API Gateway>`.

`docker-compose.aws.yml` despliega el núcleo (BFF, catalog, shipments, notifications, rabbit-admin y RabbitMQ de un nodo) **sin Kafka**. En ese entorno las rutas `/api/audit`, `/api/report` y `/api/admin/kafka` responden `503`.

## Tests

```powershell
# Backend: en cada microservicio (bff, catalog, shipments, notifications, rabbit-admin, kafka-admin, audit, report)
mvn test

# Frontend
cd frontend-rutaexpress
npm test
npm run build
```
