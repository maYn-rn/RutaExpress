#!/bin/bash
# Entrypoint de rabbit2: arranca RabbitMQ y lo une al cluster de rabbit@rabbit1.
# Idempotente: si el nodo ya es miembro del cluster (reinicio con su volumen),
# no hace reset ni join.
set -u

# Todo (servidor y rabbitmqctl) debe correr como el usuario rabbitmq: si un
# rabbitmqctl corre como root antes que el servidor, crea .erlang.cookie con
# dueno root y el servidor falla con "Error when reading .erlang.cookie: eacces".
if [ "$(id -u)" = "0" ]; then
  chown -R rabbitmq:rabbitmq /var/lib/rabbitmq
  exec gosu rabbitmq "$BASH_SOURCE" "$@"
fi

LEADER=rabbit@rabbit1

# Arranca el servidor con el entrypoint oficial, en segundo plano.
docker-entrypoint.sh rabbitmq-server &
SERVER_PID=$!

# Reenvia SIGTERM/SIGINT al servidor para que "docker stop" lo apague limpio.
trap 'kill -TERM "$SERVER_PID" 2>/dev/null; wait "$SERVER_PID"; exit 0' TERM INT

echo "[join-cluster] Esperando a que el nodo local arranque..."
until rabbitmq-diagnostics -q check_running >/dev/null 2>&1; do sleep 2; done

echo "[join-cluster] Esperando a que $LEADER este listo..."
until rabbitmq-diagnostics -q -n "$LEADER" check_running >/dev/null 2>&1; do sleep 2; done

if rabbitmqctl -q cluster_status 2>/dev/null | grep -q "$LEADER"; then
  echo "[join-cluster] Este nodo ya pertenece al cluster de $LEADER. Nada que hacer."
else
  echo "[join-cluster] Uniendo $(hostname) al cluster de $LEADER..."
  rabbitmqctl stop_app
  rabbitmqctl reset
  rabbitmqctl join_cluster "$LEADER"
  rabbitmqctl start_app
  echo "[join-cluster] Listo."
fi

wait "$SERVER_PID"
