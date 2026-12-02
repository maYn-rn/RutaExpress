import { useEffect, useState } from 'react';
import { useApiClient } from '../services/apiClient';
import { resolveErrorMessage } from '../utils/errorHandling';
import { formatDuration, formatHour } from '../utils/format';
import { statusLabel } from '../utils/shipmentStatus';

export const RANGES = [
  { value: 'last24h', label: 'Ultimas 24 horas' },
  { value: 'last7d', label: 'Ultimos 7 dias' },
  { value: 'last30d', label: 'Ultimos 30 dias' },
];

function KpiCard({ label, value, hint }) {
  return (
    <div className="kpi-card">
      <span className="kpi-label">{label}</span>
      <strong className="kpi-value">{value}</strong>
      {hint && <span className="muted">{hint}</span>}
    </div>
  );
}

/** Barras simples (una por hora) + tabla con las horas que tuvieron envios. */
function ShipmentsPerHour({ hours }) {
  const max = Math.max(1, ...hours.map((hour) => hour.count));
  const withShipments = hours.filter((hour) => hour.count > 0).reverse();

  return (
    <section className="report-section">
      <h3>Envios por hora</h3>
      <div className="hour-chart" role="img" aria-label="Grafico de envios por hora">
        {hours.map((hour) => (
          <div
            key={hour.hour}
            className="hour-bar"
            style={{ height: `${(hour.count / max) * 100}%` }}
            title={`${formatHour(hour.hour)}: ${hour.count} envio(s)`}
          />
        ))}
      </div>
      {withShipments.length === 0 ? (
        <p className="muted">No se crearon envios en este rango.</p>
      ) : (
        <table className="report-table" aria-label="Horas con envios">
          <thead>
            <tr>
              <th>Hora</th>
              <th>Envios</th>
            </tr>
          </thead>
          <tbody>
            {withShipments.map((hour) => (
              <tr key={hour.hour}>
                <td>{formatHour(hour.hour)}</td>
                <td>{hour.count}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

/**
 * /reports (solo Admin): KPIs de ms-rutaexpress-report via el BFF
 * (/api/report/kpis y /api/report/top-services).
 */
function ReportsPage() {
  const apiClient = useApiClient();
  const [range, setRange] = useState('last24h');
  const [kpis, setKpis] = useState(null);
  const [topServices, setTopServices] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    Promise.all([
      apiClient.get('/api/report/kpis', { params: { range } }),
      apiClient.get('/api/report/top-services', { params: { range, limit: 5 } }),
    ])
      .then(([kpisResponse, topResponse]) => {
        if (active) {
          setKpis(kpisResponse.data);
          setTopServices(topResponse.data);
        }
      })
      .catch((requestError) => {
        if (active) {
          setError(resolveErrorMessage(requestError, 'No se pudieron cargar los reportes.'));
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
  }, [apiClient, range]);

  const averageLeadTime = formatDuration(kpis?.averageLeadTimeSeconds);
  const activeStatuses = Object.entries(kpis?.activeByStatus ?? {});
  const services = topServices?.services ?? [];

  return (
    <div className="service-list report-page">
      <div className="report-header">
        <h2>Reportes</h2>
        <label className="range-select">
          Rango{' '}
          <select value={range} onChange={(event) => setRange(event.target.value)} disabled={loading}>
            {RANGES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>

      {loading && <p>Cargando reportes...</p>}
      {!loading && error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}

      {!loading && !error && kpis && (
        <>
          <div className="kpi-cards">
            <KpiCard label="Envios en el rango" value={kpis.totalShipments} />
            <KpiCard
              label="Tiempo medio de entrega"
              value={averageLeadTime ?? '-'}
              hint={averageLeadTime ? 'de la creacion a ENTREGADO' : 'Sin entregas en el rango'}
            />
          </div>

          <ShipmentsPerHour hours={kpis.shipmentsPerHour ?? []} />

          <div className="report-columns">
            <section className="report-section">
              <h3>Envios activos por estado</h3>
              <table className="report-table" aria-label="Envios activos por estado">
                <thead>
                  <tr>
                    <th>Estado</th>
                    <th>Envios</th>
                  </tr>
                </thead>
                <tbody>
                  {activeStatuses.map(([status, count]) => (
                    <tr key={status}>
                      <td>
                        <span className={`status-badge status-${status.toLowerCase()}`}>{statusLabel(status)}</span>
                      </td>
                      <td>{count}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </section>

            <section className="report-section">
              <h3>Servicios mas usados</h3>
              {services.length === 0 ? (
                <p className="muted">Ningun envio del rango tiene un servicio del catalogo asociado.</p>
              ) : (
                <table className="report-table" aria-label="Servicios mas usados">
                  <thead>
                    <tr>
                      <th>Servicio</th>
                      <th>Envios</th>
                    </tr>
                  </thead>
                  <tbody>
                    {services.map((service) => (
                      <tr key={service.serviceId}>
                        <td>{service.serviceName ?? `Servicio #${service.serviceId}`}</td>
                        <td>{service.count}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </section>
          </div>
        </>
      )}
    </div>
  );
}

export default ReportsPage;
