import { Link, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth';

export default function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  async function handleLogout() {
    await logout();
    navigate('/login', { replace: true });
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <Link to="/tickets" className="brand">
          <span className="brand-mark" aria-hidden="true">SD</span>
          <span>Support Desk</span>
        </Link>
        <div className="topbar-user">
          <div className="user-meta">
            <span className="user-name">{user?.fullName}</span>
            <span className="user-role">{user?.role === 'AGENT' ? 'Support Agent' : 'Customer'}</span>
          </div>
          <button type="button" className="btn btn-ghost" onClick={handleLogout}>
            Sign out
          </button>
        </div>
      </header>
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
