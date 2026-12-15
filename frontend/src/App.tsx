import { BrowserRouter, Link, Route, Routes } from 'react-router';
import { AuthProvider } from './auth';
import { Layout } from './components/Layout';
import { RequireUser } from './components/RequireUser';
import { AdminLayout } from './pages/admin/AdminLayout';
import { Cinemas } from './pages/admin/Cinemas';
import { Monitoring } from './pages/admin/Monitoring';
import { Movies } from './pages/admin/Movies';
import { Showtimes } from './pages/admin/Showtimes';
import { BookingPage } from './pages/BookingPage';
import { Home } from './pages/Home';
import { Login, Register } from './pages/Login';
import { MovieDetail } from './pages/MovieDetail';
import { MyTickets } from './pages/MyTickets';
import { Schedule } from './pages/Schedule';
import { SeatSelect } from './pages/SeatSelect';

export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Home />} />
            <Route path="lich-chieu" element={<Schedule />} />
            <Route path="movies/:id" element={<MovieDetail />} />
            <Route path="showtimes/:id" element={<SeatSelect />} />
            <Route path="login" element={<Login />} />
            <Route path="register" element={<Register />} />
            <Route path="bookings/:id" element={<RequireUser><BookingPage /></RequireUser>} />
            <Route path="tickets" element={<RequireUser><MyTickets /></RequireUser>} />
            <Route path="admin" element={<RequireUser admin><AdminLayout /></RequireUser>}>
              <Route index element={<Monitoring />} />
              <Route path="showtimes" element={<Showtimes />} />
              <Route path="movies" element={<Movies />} />
              <Route path="cinemas" element={<Cinemas />} />
            </Route>
            <Route
              path="*"
              element={
                <section className="page">
                  <h1>Không có trang này</h1>
                  <p><Link to="/lich-chieu">Xem lịch chiếu</Link> hoặc <Link to="/">danh sách phim</Link>.</p>
                </section>
              }
            />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
