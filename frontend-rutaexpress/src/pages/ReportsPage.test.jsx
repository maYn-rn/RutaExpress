import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import ReportsPage from './ReportsPage';
import { useApiClient } from '../services/apiClient';

jest.mock('../services/apiClient');

const KPIS = {
  range: 'last24h',
  shipmentsPerHour: [
    { hour: '2026-12-02T21:00:00Z', count: 1 },
    { hour: '2026-12-02T22:00:00Z', count: 4 },
  ],
  averageLeadTimeSeconds: 8130,
  activeByStatus: { CREADO: 0, ACEPTADO: 2, EN_TRANSITO: 0, FALLIDO: 0 },
  totalShipments: 5,
};
const TOP = { range: 'last24h', services: [{ serviceId: 5, serviceName: 'Express Terrestre', count: 2 }] };

describe('ReportsPage', () => {
  let apiClient;

  beforeEach(() => {
    apiClient = {
      get: jest.fn((url) => Promise.resolve({ data: url.endsWith('/kpis') ? KPIS : TOP })),
    };
    useApiClient.mockReturnValue(apiClient);
  });

  test('muestra tarjetas, envios por hora, estados activos y servicios mas usados', async () => {
    render(<ReportsPage />);

    expect(screen.getByText('Cargando reportes...')).toBeInTheDocument();
    expect(await screen.findByText('2 h 15 min')).toBeInTheDocument();
    expect(screen.getByText('5')).toBeInTheDocument();
    expect(within(screen.getByRole('table', { name: 'Horas con envios' })).getAllByRole('row')).toHaveLength(3);
    expect(within(screen.getByRole('table', { name: 'Envios activos por estado' })).getByText('Aceptado'))
      .toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'Express Terrestre' })).toBeInTheDocument();
    expect(apiClient.get).toHaveBeenCalledWith('/api/report/kpis', { params: { range: 'last24h' } });
    expect(apiClient.get).toHaveBeenCalledWith('/api/report/top-services', { params: { range: 'last24h', limit: 5 } });
  });

  test('el selector de rango vuelve a consultar con last7d', async () => {
    render(<ReportsPage />);
    await screen.findByText('2 h 15 min');

    fireEvent.change(screen.getByRole('combobox'), { target: { value: 'last7d' } });

    await waitFor(() =>
      expect(apiClient.get).toHaveBeenCalledWith('/api/report/kpis', { params: { range: 'last7d' } }));
  });

  test('sin entregas ni servicios muestra los estados vacios', async () => {
    apiClient.get.mockImplementation((url) => Promise.resolve({
      data: url.endsWith('/kpis')
        ? { ...KPIS, averageLeadTimeSeconds: null, shipmentsPerHour: [{ hour: '2026-12-02T22:00:00Z', count: 0 }] }
        : { services: [] },
    }));
    render(<ReportsPage />);

    expect(await screen.findByText('Sin entregas en el rango')).toBeInTheDocument();
    expect(screen.getByText('No se crearon envios en este rango.')).toBeInTheDocument();
    expect(screen.getByText(/ningun envio del rango tiene un servicio/i)).toBeInTheDocument();
  });

  test('un 403 del BFF muestra un error claro', async () => {
    apiClient.get.mockRejectedValue({ response: { status: 403 } });
    render(<ReportsPage />);

    expect(await screen.findByRole('alert')).toHaveTextContent('No tienes permisos');
  });
});
