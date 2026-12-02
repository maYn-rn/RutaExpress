import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import AuditPage from './AuditPage';
import { useApiClient } from '../services/apiClient';

jest.mock('../services/apiClient');

const EVENT = {
  id: 14,
  source: 'AUDIT_TIMELINE',
  eventId: 'e-14',
  type: 'SHIPMENT_STATUS_CHANGED',
  entityType: 'SHIPMENT',
  entityId: '9',
  action: 'STATUS_CHANGE',
  actor: { id: 'u-777', email: 'auditora@rutaexpress.cl', role: 'Operador' },
  origin: { ip: '200.1.2.3', service: 'ms-rutaexpress-shipments' },
  details: { before: { status: 'CREADO' }, after: { status: 'ACEPTADO' } },
  occurredAt: '2026-12-02T22:06:10.519Z',
};
const PAGE = { content: [EVENT], page: 0, size: 20, totalElements: 21, totalPages: 2 };

describe('AuditPage', () => {
  let apiClient;

  beforeEach(() => {
    apiClient = {
      get: jest.fn((url) => Promise.resolve({ data: url.includes('/timeline') ? [EVENT] : PAGE })),
    };
    useApiClient.mockReturnValue(apiClient);
  });

  test('lista los eventos con actor, IP y cambio de estado', async () => {
    render(<AuditPage />);

    expect(await screen.findByText('auditora@rutaexpress.cl')).toBeInTheDocument();
    expect(screen.getByText('200.1.2.3')).toBeInTheDocument();
    expect(screen.getByText('Registrado -> Aceptado')).toBeInTheDocument();
    expect(screen.getByText(/pagina 1 de 2/i)).toBeInTheDocument();
    expect(apiClient.get).toHaveBeenCalledWith('/api/audit/events', { params: { page: 0, size: 20 } });
  });

  test('los filtros se envian al buscar y la paginacion pide la pagina siguiente', async () => {
    render(<AuditPage />);
    await screen.findByText('auditora@rutaexpress.cl');

    fireEvent.change(screen.getByLabelText('Usuario (email)'), { target: { value: ' auditora@rutaexpress.cl ' } });
    fireEvent.change(screen.getByLabelText('Tipo de evento'), { target: { value: 'SHIPMENT_STATUS_CHANGED' } });
    fireEvent.change(screen.getByLabelText('Desde'), { target: { value: '2026-12-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }));

    await waitFor(() => {
      const params = apiClient.get.mock.calls.at(-1)[1].params;
      expect(params).toMatchObject({ page: 0, size: 20, actor: 'auditora@rutaexpress.cl', type: 'SHIPMENT_STATUS_CHANGED' });
      expect(params.from).toMatch(/^2026-1[12]-\d\dT/);
      expect(params.to).toBeUndefined();
    });

    fireEvent.click(await screen.findByRole('button', { name: 'Siguiente' }));
    await waitFor(() => expect(apiClient.get.mock.calls.at(-1)[1].params.page).toBe(1));
  });

  test('al hacer clic en un envio muestra su historia', async () => {
    render(<AuditPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'Envio #9' }));

    expect(await screen.findByRole('region', { name: 'Historia del envio 9' })).toBeInTheDocument();
    expect(apiClient.get).toHaveBeenCalledWith('/api/audit/shipments/9/timeline');
  });

  test('sin resultados y con error muestra los estados correspondientes', async () => {
    apiClient.get.mockResolvedValueOnce({ data: { content: [], totalPages: 0, totalElements: 0 } });
    const { unmount } = render(<AuditPage />);
    expect(await screen.findByText('No hay eventos de auditoria para estos filtros.')).toBeInTheDocument();
    unmount();

    apiClient.get.mockRejectedValueOnce({ response: { status: 503 } });
    render(<AuditPage />);
    expect(await screen.findByRole('alert')).toHaveTextContent('no esta disponible');
  });
});
