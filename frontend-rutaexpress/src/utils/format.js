/**
 * Duracion legible para el tiempo medio de entrega: "2 h 15 min", "45 min",
 * "30 s". Devuelve null si no hay valor (sin entregas en el rango).
 */
export function formatDuration(totalSeconds) {
  if (totalSeconds === null || totalSeconds === undefined || Number.isNaN(Number(totalSeconds))) {
    return null;
  }
  const seconds = Math.max(0, Math.round(Number(totalSeconds)));
  if (seconds < 60) {
    return `${seconds} s`;
  }
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  if (hours === 0) {
    return `${minutes} min`;
  }
  return minutes === 0 ? `${hours} h` : `${hours} h ${minutes} min`;
}

/** Hora del cubo de shipmentsPerHour ("02-12 14:00"). */
export function formatHour(value) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return date.toLocaleString([], { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
}

/** "2026-12-02" (input type=date, hora local) -> ISO-8601 del inicio o fin de ese dia. */
export function dateInputToIso(value, endOfDay = false) {
  if (!value) {
    return undefined;
  }
  const [year, month, day] = value.split('-').map(Number);
  const date = endOfDay
    ? new Date(year, month - 1, day, 23, 59, 59, 999)
    : new Date(year, month - 1, day, 0, 0, 0, 0);
  return date.toISOString();
}

// Etiquetas de los tipos de evento de Kafka (EventType en los microservicios).
export const EVENT_TYPE_LABELS = {
  SHIPMENT_CREATED: 'Envio creado',
  SHIPMENT_STATUS_CHANGED: 'Cambio de estado',
  SERVICE_CREATED: 'Servicio creado',
  SERVICE_UPDATED: 'Servicio modificado',
  SERVICE_DELETED: 'Servicio eliminado',
};
