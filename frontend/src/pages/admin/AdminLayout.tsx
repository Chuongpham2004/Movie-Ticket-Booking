import { NavLink, Outlet } from 'react-router';

export function AdminLayout() {
  return (
    <div className="admin">
      <nav className="admin-nav" aria-label="Quản trị">
        <NavLink to="/admin" end>Hệ thống</NavLink>
        <NavLink to="/admin/showtimes">Suất chiếu</NavLink>
        <NavLink to="/admin/movies">Phim</NavLink>
        <NavLink to="/admin/cinemas">Rạp và phòng</NavLink>
      </nav>
      <div className="admin-main">
        <Outlet />
      </div>
    </div>
  );
}
