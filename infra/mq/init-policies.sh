#!/bin/bash
# Aplica la politica de alta disponibilidad del cluster RabbitMQ.
# Idempotente: set_policy crea la politica o la sobrescribe con los mismos valores.
#
# ha-q: toda cola cuyo nombre empiece con "q." (q.cmd.email, q.cmd.*.dlq, ...)
# se espeja en todos los nodos (ha-mode all) y las replicas nuevas se sincronizan
# solas (ha-sync-mode automatic). Valido en RabbitMQ 3.x (deprecado en 3.13,
# eliminado en 4.x, donde se usan colas quorum).
set -euo pipefail

NODE=rabbit@rabbit1

until rabbitmq-diagnostics -q -n "$NODE" check_running >/dev/null 2>&1; do
  echo "[rabbit-init] Esperando a $NODE..."
  sleep 2
done

rabbitmqctl -n "$NODE" set_policy ha-q '^q\.' \
  '{"ha-mode":"all","ha-sync-mode":"automatic"}' \
  --priority 0 --apply-to queues

rabbitmqctl -n "$NODE" list_policies
echo "[rabbit-init] Politica ha-q aplicada."
