import { Link, NavLink, Outlet, useNavigate } from 'react-router';
import { useAuth } from '../auth';

export function Layout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  return (
    <>
      <a className="skip" href="#main">
        Bỏ qua thanh điều hướng
      </a>
      <header className="topbar">
        <Link to="/" className="wordmark">
          Chiếu Bóng
        </Link>
        <nav aria-label="Chính">
          <NavLink to="/" end>
            Phim
          </NavLink>
          {user && <NavLink to="/tickets">Vé của tôi</NavLink>}
          {user?.role === 'ADMIN' && <NavLink to="/admin">Quản trị</NavLink>}
        </nav>
        <div className="account">
          {user ? (
            <>
              <span className="who">{user.fullName}</span>
              <button
                type="button"
                className="link-button"
                onClick={async () => {
                  await logout();
                  navigate('/');
                }}
              >
                Đăng xuất
              </button>
            </>
          ) : (
            <Link to="/login" className="button button-small">
              Đăng nhập
            </Link>
          )}
        </div>
      </header>
      <main id="main">
        <Outlet />
      </main>
    </>
  );
}
