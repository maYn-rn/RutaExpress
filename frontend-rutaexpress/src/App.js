import { useState } from 'react';
import { BrowserRouter, NavLink, Navigate, Route, Routes } from 'react-router-dom';
import './App.css';
import { AuthenticatedTemplate, UnauthenticatedTemplate, useMsal } from '@azure/msal-react';
import { loginRequest } from './authConfig';
import ServiceList from './components/ServiceList';
import ShipmentList from './components/ShipmentList';
import SessionInfo from './components/SessionInfo';
import NotificationBell from './components/NotificationBell';
import { NotificationsProvider } from './notifications/NotificationsContext';
import { useUserRoles } from './auth/useUserRoles';
import { AUDIT_ROLES, REPORT_ROLES, ROLES, WRITE_ROLES, hasAnyRole } from './auth/roles';
import RoleGuard from './auth/RoleGuard';
import CustomerShipments from './components/CustomerShipments';
import ReportsPage from './pages/ReportsPage';
import AuditPage from './pages/AuditPage';

const TABS = {
  CATALOG: 'catalog',
  SHIPMENTS: 'shipments',
  SESSION: 'session',
};

function NotAllowed() {
  return (
    <p className="form-error" role="alert">
      No tienes permisos para ver esta seccion.
    </p>
  );
}

/** Inicio: pestanas de administracion (Admin/Operador) o "Mis envios" (cliente). */
function Home({ roles, email }) {
  const [activeTab, setActiveTab] = useState(TABS.CATALOG);
  // Igual que el BFF (CustomerScope): solo Admin y Operador administran.
  const isStaff = hasAnyRole(roles, WRITE_ROLES);

  // Un Auditor (sin rol de staff) no tiene envios propios: su pantalla es la auditoria.
  if (!isStaff && roles.includes(ROLES.AUDITOR)) {
    return <Navigate to="/audit" replace />;
  }
  if (!isStaff) {
    return <CustomerShipments email={email} />;
  }

  return (
    <>
      <nav className="app-tabs">
        <button
          type="button"
          className={activeTab === TABS.CATALOG ? 'tab active' : 'tab'}
          onClick={() => setActiveTab(TABS.CATALOG)}
        >
          Catalogo
        </button>
        <button
          type="button"
          className={activeTab === TABS.SHIPMENTS ? 'tab active' : 'tab'}
          onClick={() => setActiveTab(TABS.SHIPMENTS)}
        >
          Envios
        </button>
        <button
          type="button"
          className={activeTab === TABS.SESSION ? 'tab active' : 'tab'}
          onClick={() => setActiveTab(TABS.SESSION)}
        >
          Mi sesion
        </button>
      </nav>

      {activeTab === TABS.CATALOG && <ServiceList />}
      {activeTab === TABS.SHIPMENTS && <ShipmentList />}
      {activeTab === TABS.SESSION && <SessionInfo />}
    </>
  );
}

/**
 * Menu principal: los enlaces a /reports y /audit solo aparecen si el usuario
 * tiene el rol. Un usuario sin esos roles (Operador, Cliente) no ve el menu.
 */
function MainNav({ roles }) {
  const canSeeReports = hasAnyRole(roles, REPORT_ROLES);
  const canSeeAudit = hasAnyRole(roles, AUDIT_ROLES);
  if (!canSeeReports && !canSeeAudit) {
    return null;
  }
  const linkClass = ({ isActive }) => (isActive ? 'tab active' : 'tab');
  const isOnlyAuditor = !hasAnyRole(roles, WRITE_ROLES);

  return (
    <nav className="app-tabs main-nav" aria-label="Menu principal">
      {!isOnlyAuditor && (
        <NavLink to="/" end className={linkClass}>
          Inicio
        </NavLink>
      )}
      {canSeeReports && (
        <NavLink to="/reports" className={linkClass}>
          Reportes
        </NavLink>
      )}
      {canSeeAudit && (
        <NavLink to="/audit" className={linkClass}>
          Auditoria
        </NavLink>
      )}
    </nav>
  );
}

function App() {
  const { instance, accounts } = useMsal();
  const roles = useUserRoles();
  const showRoleChips = hasAnyRole(roles, [...WRITE_ROLES, ROLES.AUDITOR]);

  const handleLogin = () => {
    instance.loginRedirect(loginRequest).catch((error) => {
      console.error('Error al iniciar sesion:', error);
    });
  };

  const handleSignUp = () => {
    instance
      .loginRedirect({
        ...loginRequest,
        extraQueryParameters: { prompt: 'create' },
      })
      .catch((error) => {
        console.error('Error al registrarse:', error);
      });
  };

  const handleLogout = () => {
    instance.logoutRedirect().catch((error) => {
      console.error('Error al cerrar sesion:', error);
    });
  };

  return (
    <div className="App">
      <header className="App-header">
        <h1>RutaExpress</h1>

        <UnauthenticatedTemplate>
          <p>Debes iniciar sesion para ver el catalogo de servicios.</p>
          <button type="button" onClick={handleLogin}>
            Iniciar sesion
          </button>
          <p className="auth-secondary-action">
            ¿No tienes cuenta?{' '}
            <button type="button" className="link-button" onClick={handleSignUp}>
              Registrate
            </button>
          </p>
        </UnauthenticatedTemplate>

        <AuthenticatedTemplate>
          <NotificationsProvider>
            <BrowserRouter>
              <div className="App-user-bar">
                <span>Hola, {accounts[0]?.name}</span>
                {showRoleChips &&
                  roles.map((role) => (
                    <span key={role} className="chip">
                      {role}
                    </span>
                  ))}
                <NotificationBell />
                <button type="button" onClick={handleLogout}>
                  Cerrar sesion
                </button>
              </div>

              <MainNav roles={roles} />

              <Routes>
                <Route path="/" element={<Home roles={roles} email={accounts[0]?.username} />} />
                <Route
                  path="/reports"
                  element={
                    <RoleGuard roles={REPORT_ROLES} fallback={<NotAllowed />}>
                      <ReportsPage />
                    </RoleGuard>
                  }
                />
                <Route
                  path="/audit"
                  element={
                    <RoleGuard roles={AUDIT_ROLES} fallback={<NotAllowed />}>
                      <AuditPage />
                    </RoleGuard>
                  }
                />
                {/* La antigua analitica (/api/analytics) se reemplazo por /reports */}
                <Route path="/analytics" element={<Navigate to="/reports" replace />} />
                <Route path="*" element={<Navigate to="/" replace />} />
              </Routes>
            </BrowserRouter>
          </NotificationsProvider>
        </AuthenticatedTemplate>
      </header>
    </div>
  );
}

export default App;
