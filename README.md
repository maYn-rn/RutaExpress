# RutaExpress

Sistema de envios con frontend React autenticado con Azure AD (MSAL), un BFF
en Spring Boot que valida el JWT y microservicios desplegados en AWS
(EC2 + API Gateway + RDS MySQL), con mensajeria asincrona en RabbitMQ y Apache Kafka.

```
React (MSAL) ──JWT──▶ AWS API Gateway (JWT authorizer)
                          │
                          ▼
                     EC2: ms-rutaexpress-bff :8080  (valida issuer, audience, firma, exp y roles)
                          ├──▶ ms-rutaexpress-catalog     :8081 ──▶ RDS MySQL (catalog_db)
                          │         └─ publica eventos ──▶ Kafka (catalog-events) ──▶ ms-rutaexpress-notifications
                          ├──▶ ms-rutaexpress-shipments   :8082 ──▶ RDS MySQL (shipments_db)
                          │         ├─ publica comandos ──▶ RabbitMQ ──▶ ms-rutaexpress-notifications
                          │         └─ publica eventos ──▶ Kafka (shipment-events) ──▶ ms-rutaexpress-notifications
                          ├──▶ ms-rutaexpress-notifications :8083 ──▶ RDS MySQL (notifications_db)
                          ├──▶ ms-rutaexpress-rabbit-admin :8084 ──▶ RabbitMQ (colas, exchanges, bindings)
                          └──▶ ms-rutaexpress-kafka-admin  :8085 ──▶ Kafka (topicos, particiones, configs, lag)

Kafka = Zookeeper :2181 + 3 brokers (:9092, :9093, :9094) + Kafka-UI :8086
        (por ahora solo en docker-compose.yml local; docker-compose.aws.yml no lo incluye)
```

## Estructura

| Carpeta / archivo | Contenido |
|---|---|
| `frontend-rutaexpress/` | React + `@azure/msal-react`. Login/logout, token en cada llamada, UI segun roles |
| `ms-rutaexpress-bff/` | Backend-For-Frontend. Resource server OAuth2 + proxy a los microservicios |
| `ms-rutaexpress-catalog/` | CRUD de servicios de envio (JPA + MySQL). **Productor** Kafka (`catalog-events`) |
| `ms-rutaexpress-shipments/` | CRUD de envios con maquina de estados (JPA + MySQL). **Productor** RabbitMQ y Kafka (`shipment-events`) |
| `ms-rutaexpress-notifications/` | **Consumidores** RabbitMQ (email, bodega, etiqueta y DLQ, ACK manual) y Kafka (analitica, con DLT) + API de notificaciones, metricas y analitica (JPA + MySQL) |
| `ms-rutaexpress-rabbit-admin/` | API REST para crear/eliminar colas, exchanges y bindings |
| `ms-rutaexpress-kafka-admin/` | Aprovisiona los topicos al arrancar + API REST de topicos, particiones, configs y lag de consumer groups |
| `docker-compose.yml` | Entorno local (incluye MySQL, RabbitMQ y Kafka: Zookeeper, 3 brokers y Kafka-UI) |
| `docker-compose.aws.yml` | Despliegue en EC2 (usa Amazon RDS; RabbitMQ en la misma EC2; sin Kafka) |
| `.env.aws.example` | Variables necesarias para el despliegue en AWS |

## Seguridad

- **Azure AD App roles**: `Admin`, `Operador` y `Cliente`. Scope expuesto: `access_as_user`.
- **BFF** (`AccessRules`):

  | Operacion | Requisito |
  |---|---|
  | GET (leer) | scope `access_as_user` |
  | POST envios (solicitar envio) | rol `Admin`, `Operador` o `Cliente` |
  | POST / PUT catalogo, PUT estado de envio | rol `Admin` u `Operador` |
  | DELETE | rol `Admin` |
  | `/api/admin/rabbit/**` (administrar RabbitMQ) | rol `Admin` |
  | `/api/admin/kafka/**` (administrar Kafka: topicos, particiones, configs, consumer groups y lag) | rol `Admin` |
  | `GET /api/messaging/metrics` (tasa de DLQ) | rol `Admin` u `Operador` |
  | `GET /api/analytics/**` (analitica de eventos Kafka) | rol `Admin` u `Operador` |
  | `GET /api/notifications/me`, `PUT /api/notifications/{id}/leida` | scope `access_as_user` (solo las propias) |

  Solo `Admin` y `Operador` ven todos los envios. Cualquier otro usuario
  (`Cliente` o sin rol asignado) ve y crea unicamente envios a su nombre: el BFF toma el email del token (`email` / `preferred_username`) y
  lo usa para filtrar `GET /api/shipments`, para forzar `clienteEmail` en
  `POST /api/shipments` y para responder `404` ante un envio ajeno.

  Respuestas: `401` token ausente/invalido/expirado o audience incorrecto,
  `403` sin rol/scope, `503` si un microservicio no responde. `GET /api/me`
  devuelve los roles, scopes y authorities que el BFF extrajo del token.
- **API Gateway**: JWT authorizer con el mismo issuer y audience que el BFF.
- **Frontend**: lee `roles` y `scp` desde los claims del token. `Admin` y
  `Operador` ven las pestanas Catalogo, Envios y "Mi sesion", con las acciones
  que su rol permite. Cualquier otro usuario ve solo **"Mis envios"**: sus
  envios con el estado actual (y el motivo si la entrega fallo o se cancelo),
  la campana de avisos y un aviso emergente cuando un envio cambia de estado
  (los avisos se consultan cada 15 s).

## Mensajeria (RabbitMQ)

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

## Mensajeria con Apache Kafka

Kafka funciona **en paralelo** a RabbitMQ, no lo reemplaza:

| | RabbitMQ | Kafka |
|---|---|---|
| Que transporta | **Comandos** puntuales: enviar un email, generar un ticket de bodega, generar una etiqueta | **Eventos** de negocio: "se creo el envio", "cambio de estado", "se actualizo el servicio" |
| Vida del mensaje | Se elimina al confirmarse (ACK) | Queda en un **historial durable** (30 dias o compactado) |
| Lectores | Un consumidor por cola | **Varios consumer groups** leen el mismo topico, cada uno con su propio offset |
| Repeticion | No | Si: un grupo nuevo (o un reset de offsets) vuelve a leer el historial desde el inicio |

Los nombres de topicos, consumer groups y servidores estan en el
`application.yml` de cada servicio (`app.kafka.*`). Si Kafka falla, el error
solo queda en el log: la respuesta HTTP y RabbitMQ no se ven afectados.

### Arquitectura

```
ms-rutaexpress-shipments ──(productor)──▶ shipment-events ──┐
ms-rutaexpress-catalog   ──(productor)──▶ catalog-events  ──┼──▶ ms-rutaexpress-notifications (consumidores)
                                                            │       └─ fallos ──▶ <topico>.DLT
                 Zookeeper :2181 + 3 brokers (kafka-broker-1/2/3)
                                                            │
ms-rutaexpress-kafka-admin :8085 ──(AdminClient)────────────┘   Kafka-UI :8086
```

| Componente | Contenedor | Puerto (host) | Rol |
|---|---|---|---|
| Zookeeper | `rutaexpress-zookeeper` | 2181 | Coordinacion del cluster |
| `kafka-broker-1/2/3` | `rutaexpress-kafka-1/2/3` | 9092 / 9093 / 9094 | 3 brokers; en la red Docker: `kafka-broker-1:29092,kafka-broker-2:29093,kafka-broker-3:29094` |
| Kafka-UI | `rutaexpress-kafka-ui` | 8086 | Panel web para ver topicos, mensajes y consumer groups |
| `ms-rutaexpress-kafka-admin` | `rutaexpress-kafka-admin` | 8085 | Aprovisiona los topicos y expone la API de administracion |
| `ms-rutaexpress-shipments` | `rutaexpress-shipments` | 8082 | **Productor** de `shipment-events` (`KafkaShipmentEventPublisher`) |
| `ms-rutaexpress-catalog` | `rutaexpress-catalog` | 8081 | **Productor** de `catalog-events` (`CatalogEventPublisher`) |
| `ms-rutaexpress-notifications` | `rutaexpress-notifications` | 8083 | **Consumidores** (`ShipmentEventsListener`, `CatalogEventsListener`) y API de analitica |

Brokers: `KAFKA_DEFAULT_REPLICATION_FACTOR=3`, `KAFKA_MIN_INSYNC_REPLICAS=2` y
`KAFKA_AUTO_CREATE_TOPICS_ENABLE=false` (un topico que no esta declarado no
se crea por accidente). Los productores usan `acks=all`,
`enable.idempotence=true` y `max.block.ms=5000`.

### Topicos

Se **aprovisionan solos** al arrancar `kafka-admin` (`TopicProvisioner`, lista
declarativa en `app.kafka.provisioning.topics`). Al arrancar reintenta la
conexion hasta 10 veces, cada 5 s, porque el contenedor puede levantar antes
que los brokers. Repetirlo da el mismo resultado: crea solo lo que falta y, en
topicos que ya existen, no toca las particiones y solo ajusta `retention.ms` y
`cleanup.policy`. En el log deja una linea `[PROVISIONING]` por topico, con
`CREADO`, `ACTUALIZADO` u `OMITIDO`.

| Topico | Particiones | RF | Retencion | `cleanup.policy` | Key de particion |
|---|---|---|---|---|---|
| `shipment-events` | 3 | 3 | 30 dias (`2592000000` ms) | `delete` | `shipmentId` |
| `catalog-events` | 3 | 3 | — (sin borrado por antiguedad) | `compact` | `serviceId` |
| `shipment-events.DLT` | 3 | 3 | 30 dias | `delete` | la del mensaje original |
| `catalog-events.DLT` | 3 | 3 | 30 dias | `delete` | la del mensaje original |

Por que esos valores:

- **3 particiones**: es el paralelismo maximo de un consumer group (3 hilos en
  notifications, uno por particion).
- **RF 3 + `min.insync.replicas=2`**: cada particion tiene copia en los 3
  brokers. Con `acks=all` el cluster sigue aceptando escrituras y no pierde
  datos aunque caiga 1 broker.
- **Key = id de la entidad**: todos los eventos de un mismo envio o servicio
  caen en la misma particion, asi que se consumen **en orden**. Por ejemplo,
  `CREADO → ACEPTADO → EN_TRANSITO` nunca se desordena.
- **`shipment-events` con `delete` y 30 dias**: es un historial de hechos, no
  un estado. Se conserva un mes para auditoria y para repetir la lectura.
- **`catalog-events` con `compact`**: Kafka guarda al menos el **ultimo evento
  de cada `serviceId`**. El topico funciona como la foto vigente del catalogo y
  un consumidor nuevo la reconstruye leyendo desde el inicio. Con compactacion
  no se borra por antiguedad, por eso no se define una retencion.
- **DLT con 3 particiones**: el `DeadLetterPublishingRecoverer` publica en la
  **misma particion** que tenia el mensaje original. Usan `delete` con 30 dias
  porque interesa conservar cada fallo para investigarlo, no solo el ultimo.

### Formato del evento (`EventEnvelope`)

Es el mismo envelope que viaja por RabbitMQ: `type`, `eventId`, `timestamp`,
`traceId`, `correlationId` y `data`. Se serializa a JSON con el `ObjectMapper`
de Spring y se envia como `String`.

| Topico | `type` |
|---|---|
| `shipment-events` | `SHIPMENT_CREATED`, `SHIPMENT_STATUS_CHANGED` |
| `catalog-events` | `SERVICE_CREATED`, `SERVICE_UPDATED`, `SERVICE_DELETED` |

Ejemplo de un mensaje de `shipment-events` (key `"7"`):

```json
{
  "type": "SHIPMENT_STATUS_CHANGED",
  "eventId": "3f0b9c4e-8a51-4c2e-9d7a-1b6e2f4c8a90",
  "timestamp": "2026-11-30T15:04:05.123Z",
  "traceId": "c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f",
  "correlationId": "shipment-7",
  "data": {
    "shipmentId": 7,
    "origen": "Santiago",
    "destino": "Valparaiso",
    "pesoKg": 2.5,
    "clienteNombre": "Juan Perez",
    "clienteEmail": "juan.perez@example.com",
    "estadoAnterior": "EN_TRANSITO",
    "estado": "ENTREGADO",
    "motivo": null
  }
}
```

En `catalog-events`, `data` lleva `serviceId`, `nombre`, `tipo`, `tarifaBase`,
`capacidadTotal` y `capacidadDisponible`.

### Consumer groups

| Consumer group | Topico | Que hace | Tabla |
|---|---|---|---|
| `notifications-shipment-analytics` | `shipment-events` | Cuenta los eventos por estado del envio (`ShipmentAnalyticsService`) | `shipment_event_stat` |
| `notifications-catalog-analytics` | `catalog-events` | Mantiene la ultima foto de cada servicio; `SERVICE_DELETED` borra la fila (`CatalogSnapshotService`) | `catalog_snapshot` |

- Los listeners solo deserializan y validan el JSON. La logica de negocio esta
  en los servicios.
- `auto.offset.reset=earliest`: un grupo nuevo lee el topico desde el primer
  mensaje.
- **`app.kafka.consumer.concurrency: 3`**: cada `@KafkaListener` levanta 3
  hilos consumidores, todos con el mismo `group.id`. Kafka asigna cada
  particion a **un solo miembro** del grupo, asi que cada hilo queda con 1 de
  las 3 particiones y las procesa en paralelo.
- Si se levanta otra instancia de notifications, el grupo se **rebalancea** y
  las 3 particiones se reparten entre los 6 miembros. Los que sobran (mas
  miembros que particiones) quedan ociosos.
- Como dos particiones pueden traer el mismo estado al mismo tiempo, el conteo
  se hace con un `UPDATE ... SET event_count = event_count + 1` atomico.

### Manejo de errores (DLT)

Esta configurado en `KafkaConsumerConfig` (`DefaultErrorHandler` +
`DeadLetterPublishingRecoverer`), y es el equivalente a la DLQ de RabbitMQ:

| Situacion | Accion | Destino |
|---|---|---|
| Procesado | commit del offset | sigue con el siguiente |
| Error al procesar | hasta **3 intentos** (original + 2 reintentos), con **1 s** de espera entre cada uno. Cada fallo deja un WARN `[KAFKA] Intento N fallido \| topico-particion@offset` | mismo topico |
| Fallan los 3 intentos | log ERROR `[KAFKA-DLT]` y se publica en el DLT | `<topico>.DLT` (misma particion) |
| JSON invalido o datos faltantes (`InvalidMessageException`) | no se reintenta | `<topico>.DLT` directo |

Formato del log antes de reenviar al DLT:

```
[KAFKA-DLT] Enviando a shipment-events.DLT | topic=shipment-events particion=1 offset=42 key=7 | cl.duoc...InvalidMessageException: JSON invalido en shipment-events: ...
```

Despues de reenviar al DLT, el consumidor sigue con el siguiente mensaje: un
mensaje malo no bloquea la particion.

### Endpoints

**Administracion de Kafka** (via BFF: `/api/admin/kafka`, rol **Admin**;
`kafka-admin` los expone en `:8085` sin el prefijo)

| Metodo | Ruta | Cuerpo | Respuesta |
|---|---|---|---|
| GET | `/topics` | | 200: topicos con particiones, RF y configs (sin los internos `__*`) |
| GET | `/topics/{name}` | | 200 (lider, replicas e ISR por particion) / 404 |
| POST | `/topics` | `{"name","partitions","replicationFactor","retentionMs?","cleanupPolicy?"}` | 201 / 400 / 409 |
| PUT | `/topics/{name}/partitions` | `{"newPartitionCount"}` (solo aumentar) | 200 / 400 / 404 |
| PUT | `/topics/{name}/config` | `{"retentionMs?","cleanupPolicy?"}` (al menos uno) | 200 / 400 / 404 |
| DELETE | `/topics/{name}` | | 204 / 404 |
| GET | `/consumer-groups` | | 200: `[{"groupId","state"}]` |
| GET | `/consumer-groups/{groupId}` | | 200: `{"groupId","state","totalLag","partitions":[{"topic","partition","currentOffset","endOffset","lag"}]}` / 404 |

`lag = endOffset - currentOffset`: son los mensajes que el grupo aun no
procesa. `cleanupPolicy` admite `delete`, `compact`, `compact,delete` o
`delete,compact`. Si Kafka no responde, la API devuelve `503`.

**Analitica** (via BFF, roles **Admin** u **Operador**; datos construidos por
los consumidores)

| Metodo | Ruta | Respuesta |
|---|---|---|
| GET | `/api/analytics/shipments` | Eventos por estado, de mayor a menor: `[{"status","eventCount","lastEventAt"}]` |
| GET | `/api/analytics/catalog` | Foto actual del catalogo: `[{"serviceId","nombre","capacidadDisponible","tarifaBase","lastUpdated"}]` |

### Como levantar y probar

```powershell
docker compose up -d --build
docker compose logs -f kafka-admin notifications   # [PROVISIONING] ... y [KAFKA-CONSUMER] ...
```

- **Kafka-UI**: http://localhost:8086 (cluster `rutaexpress`).
- Fuera de Docker, los servicios se conectan con
  `KAFKA_BOOTSTRAP_SERVERS=localhost:9092,localhost:9093,localhost:9094`.

Para ver un evento recorrer todo el flujo:

1. **Crear un envio** desde el frontend (Admin u Operador) o directo contra
   shipments:
   ```powershell
   curl.exe -X POST http://localhost:8082/api/shipments -H "Content-Type: application/json" `
     -d '{\"origen\":\"Santiago\",\"destino\":\"Valparaiso\",\"pesoKg\":2.5,\"clienteNombre\":\"Juan Perez\",\"clienteEmail\":\"juan.perez@example.com\"}'
   ```
   En `docker compose logs shipments` aparece
   `[KAFKA] SHIPMENT_CREATED publicado | envio id=... | shipment-events-<particion>@<offset>`.
   Luego cambia su estado con `PUT /api/shipments/{id}/estado`, cuerpo
   `{"estado":"ACEPTADO"}`.
2. **Ver el mensaje en Kafka-UI**: Topics → `shipment-events` → Messages. Ahi
   se ven la key (id del envio), la particion, el offset y el JSON del envelope.
3. **Ver la analitica**: en `GET /api/analytics/shipments` (via BFF), o en
   http://localhost:8083/api/analytics/shipments, `CREADO` y `ACEPTADO` suben
   en 1.
4. **Ver el lag**: en
   http://localhost:8085/consumer-groups/notifications-shipment-analytics (o
   `GET /api/admin/kafka/consumer-groups/notifications-shipment-analytics` via
   BFF), `totalLag` deberia ser `0`. Para ver el lag subir:
   `docker compose stop notifications`, crear un par de envios, revisar el lag
   y `docker compose start notifications`. El grupo retoma desde su offset y
   el lag vuelve a `0`.
5. **(Opcional) Probar el DLT**: en Kafka-UI → `shipment-events` → Produce
   Message, publica un texto que no sea JSON. En notifications aparece
   `[KAFKA-DLT]` y el mensaje queda en `shipment-events.DLT`.

## Ejecutar en local

Requisitos: Docker Desktop y Node.js.

```powershell
docker compose up --build          # mysql, rabbitmq, kafka (zookeeper + 3 brokers), 6 microservicios; bff en 8080
                                   # panel RabbitMQ: http://localhost:15672 (admin / admin123)
                                   # Kafka-UI: http://localhost:8086

cd frontend-rutaexpress
copy .env.example .env             # completar con los datos de Azure
npm install
npm start                          # http://localhost:3000
```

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

## Tests

```powershell
# Backend (en cada microservicio, requiere JDK 21 + Maven o Docker)
mvn test

# Frontend
cd frontend-rutaexpress
npm test
```
