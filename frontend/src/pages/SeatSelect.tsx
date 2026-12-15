import { useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router';
import { api, ApiError, idempotencyKey } from '../api';
import { useAuth } from '../auth';
import { ErrorNote } from '../components/ErrorNote';
import { SeatMap } from '../components/SeatMap';
import { clock, longDay, MAX_SEATS_TEXT, vnd } from '../format';
import { MAX_SEATS, toggle } from '../seats';
import type { Booking, Seat, Showtime } from '../types';
import { useLoad } from '../useLoad';

export function SeatSelect() {
  const { id = '' } = useParams();
  const { user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const showtime = useLoad(() => api<Showtime>(`/api/v1/showtimes/${id}`, { auth: false }), [id]);
  const seats = useLoad(() => api<Seat[]>(`/api/v1/showtimes/${id}/seats`, { auth: false }), [id]);
  const [selected, setSelected] = useState<string[]>([]);
  const [error, setError] = useState<unknown>(null);
  const [holding, setHolding] = useState(false);
  // The same key while the selection is unchanged, so a retried click cannot book twice.
  const key = useRef({ selection: '', value: '' });

  if (showtime.error) return <div className="page"><ErrorNote error={showtime.error} onRetry={showtime.reload} /></div>;
  if (!showtime.data || !seats.data) return <p className="page quiet">Đang tải sơ đồ ghế…</p>;
  const s = showtime.data;
  const chosen = seats.data.filter((seat) => selected.includes(seat.seatId));
  const total = chosen.reduce((sum, seat) => sum + seat.price, 0);
  const started = new Date(s.startsAt) <= new Date();

  async function hold() {
    if (!user) {
      navigate('/login', { state: { from: location.pathname } });
      return;
    }
    const selection = [...selected].sort().join(',');
    if (key.current.selection !== selection) key.current = { selection, value: idempotencyKey() };
    setHolding(true);
    setError(null);
    try {
      const booking = await api<Booking>('/api/v1/bookings', {
        method: 'POST',
        headers: { 'Idempotency-Key': key.current.value },
        body: { showtimeId: id, seatIds: selected },
      });
      navigate(`/bookings/${booking.id}`);
    } catch (e) {
      setError(e);
      if (e instanceof ApiError && e.code === 'SEAT_TAKEN') {
        setSelected([]);
        seats.reload();
      }
    } finally {
      setHolding(false);
    }
  }

  return (
    <div className="page seats-page">
      <header className="seats-head">
        <p>
          <Link to={`/movies/${s.movieId}`}>{s.movieTitle}</Link>
        </p>
        <h1>
          {clock(s.startsAt)} <span>{longDay(s.startsAt)}</span>
        </h1>
        <p className="quiet">
          {s.cinemaName}, {s.roomName}
        </p>
      </header>

      {s.status === 'CANCELLED' ? (
        <p className="notice notice-red">Suất chiếu này đã bị hủy. Những ai đã mua vé sẽ được hoàn tiền.</p>
      ) : started ? (
        <p className="notice">Suất chiếu đã bắt đầu, không bán thêm vé.</p>
      ) : (
        <div className="seats-layout">
          <SeatMap seats={seats.data} selected={selected} onToggle={(seat) => setSelected((sel) => toggle(sel, seat))} />
          <aside className="summary" aria-live="polite">
            <h2>Ghế của bạn</h2>
            {chosen.length === 0 ? (
              <p className="quiet">Chọn tối đa {MAX_SEATS_TEXT} trên sơ đồ.</p>
            ) : (
              <ul className="summary-seats">
                {chosen.map((seat) => (
                  <li key={seat.seatId}>
                    <span>{seat.label}</span>
                    <span>{vnd(seat.price)}</span>
                  </li>
                ))}
              </ul>
            )}
            {selected.length >= MAX_SEATS && <p className="quiet">Mỗi lần đặt được tối đa {MAX_SEATS} ghế.</p>}
            <p className="summary-total">
              <span>Tổng</span>
              <strong>{vnd(total)}</strong>
            </p>
            <ErrorNote error={error} />
            <button type="button" className="button" disabled={chosen.length === 0 || holding} onClick={hold}>
              {!user ? 'Đăng nhập để giữ ghế' : holding ? 'Đang giữ ghế…' : `Giữ ${chosen.length || ''} ghế`.replace('  ', ' ')}
            </button>
            <p className="quiet small">Ghế được giữ 5 phút để bạn thanh toán.</p>
          </aside>
        </div>
      )}
    </div>
  );
}
