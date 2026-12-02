import { useCallback, useEffect, useState } from 'react';
import { useApiClient } from '../services/apiClient';
import { resolveErrorMessage } from '../utils/errorHandling';
import { EVENT_TYPE_LABELS, dateInputToIso } from '../utils/format';
import { formatDateTime, statusLabel } from '../utils/shipmentStatus';

const PAGE_SIZE = 20;
const EMPTY_FILTERS = { actor: '', type: '', from: '', to: '' };

function eventTypeLabel(type) {
  return EVENT_TYPE_LABELS[type] ?? type;
}

/** "CREADO -> ACEPTADO" cuando el evento registra un cambio de estado. */
function statusChange(details) {
  const before = details?.before?.status;
  const after = details?.after?.status;
  if (!after) {
    return null;
  }
  return before ? `${statusLabel(before)} -> ${statusLabel(after)}` : statusLabel(after);
}

function actorLabel(actor) {
  if (!actor?.email || actor.email === 'system') {
    return 'Sistema';
  }
  return actor.email;
}

/** Historia completa de un envio (ambas fuentes de auditoria), de la mas antigua a la mas reciente. */
function ShipmentTimeline({ apiClient, shipmentId, onClose }) {
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    apiClient
      .get(`/api/audit/shipments/${shipmentId}/timeline`)
      .then((response) => {
        if (active) {
          setEntries(Array.isArray(response.data) ? response.data : []);
        }
      })
      .catch((requestError) => {
        if (active) {
          setError(resolveErrorMessage(requestError, 'No se pudo cargar la historia del envio.'));
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [apiClient, shipmentId]);

  return (
    <section className="report-section audit-timeline" aria-label={`Historia del envio ${shipmentId}`}>
      <div className="report-header">
        <h3>Historia del envio #{shipmentId}</h3>
        <button type="button" onClick={onClose}>
          Cerrar
        </button>
      </div>
      {loading && <p>Cargando historia...</p>}
      {!loading && error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
      {!loading && !error && entries.length === 0 && <p className="muted">Este envio no tiene eventos auditados.</p>}
      {!loading && !error && entries.length > 0 && (
        <ol className="timeline-list">
          {entries.map((entry) => (
            <li key={entry.id} className="timeline-item">
              <span className="timeline-date">{formatDateTime(entry.occurredAt)}</span>
              <strong>{eventTypeLabel(entry.type)}</strong>
              {statusChange(entry.details) && <span> · {statusChange(entry.details)}</span>}
              <span className="muted">
                {' '}
                · {actorLabel(entry.actor)}
                {entry.actor?.role && entry.actor.role !== 'system' ? ` (${entry.actor.role})` : ''}
                {entry.origin?.ip ? ` · IP ${entry.origin.ip}` : ''} · {entry.source}
              </span>
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

/**
 * /audit (Admin y Auditor): eventos de ms-rutaexpress-audit via el BFF
 * (/api/audit/events y /api/audit/shipments/{id}/timeline).
 */
function AuditPage() {
  const apiClient = useApiClient();
  const [draft, setDraft] = useState(EMPTY_FILTERS);
  const [filters, setFilters] = useState(EMPTY_FILTERS);
  const [page, setPage] = useState(0);
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [selectedShipment, setSelectedShipment] = useState(null);

  const buildParams = useCallback(() => {
    const params = { page, size: PAGE_SIZE };
    if (filters.actor.trim()) {
      params.actor = filters.actor.trim();
    }
    if (filters.type) {
      params.type = filters.type;
    }
    const from = dateInputToIso(filters.from);
    const to = dateInputToIso(filters.to, true);
    if (from) {
      params.from = from;
    }
    if (to) {
      params.to = to;
    }
    return params;
  }, [filters, page]);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    apiClient
      .get('/api/audit/events', { params: buildParams() })
      .then((response) => {
        if (active) {
          setResult(response.data);
        }
      })
      .catch((requestError) => {
        if (active) {
          setError(resolveErrorMessage(requestError, 'No se pudieron cargar los eventos de auditoria.'));
        }
      })
      .finally(() => {
        if (active) {
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [apiClient, buildParams]);

  const handleChange = (field) => (event) => {
    setDraft((prev) => ({ ...prev, [field]: event.target.value }));
  };

  const handleSearch = (event) => {
    event.preventDefault();
    setPage(0);
    setFilters(draft);
  };

  const handleClear = () => {
    setDraft(EMPTY_FILTERS);
    setFilters(EMPTY_FILTERS);
    setPage(0);
  };

  const events = result?.content ?? [];
  const totalPages = result?.totalPages ?? 0;

  return (
    <div className="service-list audit-page">
      <h2>Auditoria</h2>

      <form className="service-form audit-filters" onSubmit={handleSearch}>
        <div className="service-form-grid">
          <div className="form-field">
            <label htmlFor="audit-actor">Usuario (email)</label>
            <input id="audit-actor" type="text" value={draft.actor} onChange={handleChange('actor')} />
          </div>
          <div className="form-field">
            <label htmlFor="audit-type">Tipo de evento</label>
            <select id="audit-type" value={draft.type} onChange={handleChange('type')}>
              <option value="">Todos</option>
              {Object.entries(EVENT_TYPE_LABELS).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="audit-from">Desde</label>
            <input id="audit-from" type="date" value={draft.from} onChange={handleChange('from')} />
          </div>
          <div className="form-field">
            <label htmlFor="audit-to">Hasta</label>
            <input id="audit-to" type="date" value={draft.to} onChange={handleChange('to')} />
          </div>
        </div>
        <div className="service-actions">
          <button type="submit">Buscar</button>
          <button type="button" onClick={handleClear}>
            Limpiar filtros
          </button>
        </div>
      </form>

      {selectedShipment && (
        <ShipmentTimeline
          apiClient={apiClient}
          shipmentId={selectedShipment}
          onClose={() => setSelectedShipment(null)}
        />
      )}

      {loading && <p>Cargando eventos...</p>}
      {!loading && error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
      {!loading && !error && events.length === 0 && (
        <p className="muted">No hay eventos de auditoria para estos filtros.</p>
      )}

      {!loading && !error && events.length > 0 && (
        <>
          <table className="report-table audit-table" aria-label="Eventos de auditoria">
            <thead>
              <tr>
                <th>Fecha</th>
                <th>Evento</th>
                <th>Entidad</th>
                <th>Detalle</th>
                <th>Usuario</th>
                <th>Rol</th>
                <th>IP</th>
                <th>Fuente</th>
              </tr>
            </thead>
            <tbody>
              {events.map((event) => (
                <tr key={event.id}>
                  <td>{formatDateTime(event.occurredAt)}</td>
                  <td>{eventTypeLabel(event.type)}</td>
                  <td>
                    {event.entityType === 'SHIPMENT' ? (
                      <button
                        type="button"
                        className="link-button"
                        onClick={() => setSelectedShipment(event.entityId)}
                        title="Ver la historia del envio"
                      >
                        Envio #{event.entityId}
                      </button>
                    ) : (
                      `Servicio #${event.entityId}`
                    )}
                  </td>
                  <td>{statusChange(event.details) ?? event.action}</td>
                  <td>{actorLabel(event.actor)}</td>
                  <td>{event.actor?.role && event.actor.role !== 'system' ? event.actor.role : '-'}</td>
                  <td>{event.origin?.ip ?? '-'}</td>
                  <td>{event.source}</td>
                </tr>
              ))}
            </tbody>
          </table>

          <div className="pagination">
            <button type="button" disabled={page === 0} onClick={() => setPage((current) => current - 1)}>
              Anterior
            </button>
            <span>
              Pagina {page + 1} de {Math.max(totalPages, 1)} · {result.totalElements} eventos
            </span>
            <button
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((current) => current + 1)}
            >
              Siguiente
            </button>
          </div>
        </>
      )}
    </div>
  );
}

export default AuditPage;
