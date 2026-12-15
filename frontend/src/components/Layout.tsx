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
      <div className="utility">
        <div className="utility-inner">
          {user ? (
            <>
              <NavLink to="/tickets">Vé của tôi</NavLink>
              {user.role === 'ADMIN' && <NavLink to="/admin">Quản trị</NavLink>}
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
            <>
              <Link to="/register">Đăng ký</Link>
              <Link to="/login">Đăng nhập</Link>
            </>
          )}
        </div>
      </div>
      <header className="masthead">
        <Link to="/" className="wordmark">
          Chiếu Bóng
        </Link>
        <nav aria-label="Chính">
          <NavLink to="/lich-chieu">Lịch chiếu</NavLink>
          <NavLink to="/" end>
            Phim
          </NavLink>
          <NavLink to="/tickets">Vé của tôi</NavLink>
        </nav>
        <Link to="/lich-chieu" className="button button-red buy">
          Mua vé
        </Link>
      </header>
      <main id="main">
        <Outlet />
      </main>
      <footer className="footer">
        <div className="footer-inner">
          <div>
            <p className="wordmark">Chiếu Bóng</p>
            <p>Đặt vé xem phim: chọn suất, chọn ghế, giữ chỗ 5 phút và thanh toán.</p>
          </div>
          <div>
            <h2>Đặt vé</h2>
            <ul>
              <li><Link to="/lich-chieu">Lịch chiếu</Link></li>
              <li><Link to="/">Phim đang chiếu</Link></li>
              <li><Link to="/tickets">Vé của tôi</Link></li>
            </ul>
          </div>
          <div>
            <h2>Tài khoản</h2>
            <ul>
              <li><Link to="/register">Đăng ký</Link></li>
              <li><Link to="/login">Đăng nhập</Link></li>
            </ul>
          </div>
          <div>
            <h2>Về trang này</h2>
            <p>Dự án môn học DevOps. Phim, suất chiếu và thanh toán đều là dữ liệu mô phỏng, không có giao dịch thật.</p>
          </div>
        </div>
      </footer>
    </>
  );
}
