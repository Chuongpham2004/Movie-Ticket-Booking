import { Link } from 'react-router';
import { api } from '../api';
import { ErrorNote } from '../components/ErrorNote';
import { Ticket } from '../components/Ticket';
import type { Booking } from '../types';
import { useLoad } from '../useLoad';

export function MyTickets() {
  const bookings = useLoad(() => api<Booking[]>('/api/v1/bookings'), []);
  const upcoming = bookings.data?.filter((b) => new Date(b.startsAt) > new Date() && b.status !== 'EXPIRED' && b.status !== 'PAYMENT_FAILED') ?? [];
  const rest = bookings.data?.filter((b) => !upcoming.includes(b)) ?? [];

  return (
    <div className="page tickets-page">
      <h1>Vé của tôi</h1>
      <ErrorNote error={bookings.error} onRetry={bookings.reload} />
      {bookings.data?.length === 0 && (
        <p className="quiet">
          Bạn chưa đặt vé nào. <Link to="/">Chọn một phim</Link>
        </p>
      )}
      {upcoming.length > 0 && (
        <section aria-labelledby="upcoming-title">
          <h2 id="upcoming-title">Sắp tới</h2>
          <div className="ticket-list">
            {upcoming.map((b) => (
              <Link key={b.id} to={`/bookings/${b.id}`} className="ticket-link">
                <Ticket booking={b} />
              </Link>
            ))}
          </div>
        </section>
      )}
      {rest.length > 0 && (
        <section aria-labelledby="past-title">
          <h2 id="past-title">Đã qua và không thành công</h2>
          <div className="ticket-list">
            {rest.map((b) => (
              <Link key={b.id} to={`/bookings/${b.id}`} className="ticket-link">
                <Ticket booking={b} />
              </Link>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
