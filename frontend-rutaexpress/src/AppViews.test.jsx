import { render, screen } from '@testing-library/react';
import App from './App';
import { useUserRoles } from './auth/useUserRoles';
import { useApiClient } from './services/apiClient';

jest.mock('@azure/msal-react', () => ({
  useMsal: () => ({
    instance: { loginRedirect: jest.fn(), logoutRedirect: jest.fn() },
    accounts: [{ name: 'Ana Cliente', username: 'ana@rutaexpress.cl' }],
  }),
  AuthenticatedTemplate: ({ children }) => children,
  UnauthenticatedTemplate: () => null,
}));
jest.mock('./auth/useUserRoles', () => ({ useUserRoles: jest.fn() }));
jest.mock('./services/apiClient');

describe('Vista segun el rol', () => {
  beforeEach(() => {
    // BrowserRouter usa la URL real de jsdom: cada test parte desde "/"
    window.history.pushState({}, '', '/');
    useApiClient.mockReturnValue({ get: jest.fn().mockResolvedValue({ data: [] }), put: jest.fn() });
  });

  test.each([[['Cliente']], [[]]])('roles %p ven solo "Mis envios", sin catalogo ni pestanas', async (roles) => {
    useUserRoles.mockReturnValue(roles);
    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Mis envios' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Catalogo' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Mi sesion' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /avisos/i })).toBeInTheDocument();
  });

  test('Operador mantiene las pestanas de administracion', async () => {
    useUserRoles.mockReturnValue(['Operador']);
    render(<App />);

    expect(await screen.findByRole('button', { name: 'Catalogo' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Envios' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Mis envios' })).not.toBeInTheDocument();
  });

  test('Auditor entra directo a la auditoria y solo ve ese enlace', async () => {
    useUserRoles.mockReturnValue(['Auditor']);
    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Auditoria' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Auditoria' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Reportes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Mis envios' })).not.toBeInTheDocument();
  });

  test('Admin ve los enlaces a Reportes y Auditoria', async () => {
    useUserRoles.mockReturnValue(['Admin']);
    render(<App />);

    expect(await screen.findByRole('link', { name: 'Reportes' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Auditoria' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Catalogo' })).toBeInTheDocument();
  });

  test('Operador no ve el menu de Reportes ni Auditoria', async () => {
    useUserRoles.mockReturnValue(['Operador']);
    render(<App />);

    await screen.findByRole('button', { name: 'Catalogo' });
    expect(screen.queryByRole('link', { name: 'Reportes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Auditoria' })).not.toBeInTheDocument();
  });
});
