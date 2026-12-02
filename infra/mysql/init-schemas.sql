-- Esquemas adicionales de RutaExpress. Lo ejecuta el contenedor mysql-init del
-- docker-compose.yml raiz en CADA arranque (como root), despues de que MySQL
-- este sano. Es idempotente: se puede correr las veces que sea.
--
-- Por que no basta con createDatabaseIfNotExist en la URL JDBC: catalog_user
-- solo tiene permisos sobre catalog_db (MYSQL_DATABASE), asi que no puede crear
-- otro esquema. Y /docker-entrypoint-initdb.d solo corre con el volumen vacio,
-- por lo que no sirve para un volumen mysql_data que ya existe.

-- ms-rutaexpress-audit: base propia
CREATE DATABASE IF NOT EXISTS rutaexpress_audit CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON rutaexpress_audit.* TO 'catalog_user'@'%';

-- ms-rutaexpress-report: base propia
CREATE DATABASE IF NOT EXISTS rutaexpress_report CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON rutaexpress_report.* TO 'catalog_user'@'%';

FLUSH PRIVILEGES;

-- ms-rutaexpress-notifications ya no consume Kafka (fase 4): se eliminan las
-- tablas de su antigua analitica. ddl-auto=update nunca borra tablas, por eso
-- se hace aqui. Idempotente (IF EXISTS).
DROP TABLE IF EXISTS catalog_db.shipment_event_stat;
DROP TABLE IF EXISTS catalog_db.catalog_snapshot;
