import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { api, ApiError } from '../api';
import { ErrorNote } from '../components/ErrorNote';
import { Ticket } from '../components/Ticket';
import { countdown, vnd } from '../format';
import type { Booking, Payment } from '../types';
import { useLoad } from '../useLoad';

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

export function BookingPage() {
  const { id = '' } = useParams();
  const booking = useLoad(() => api<Booking>(`/api/v1/bookings/${id}`), [id]);
  const [now, setNow] = useState(Date.now());
  const [paying, setPaying] = useState<'SUCCESS' | 'FAILURE' | null>(null);
  const [error, setError] = useState<unknown>(null);
  const b = booking.data;
  const waiting = paying !== null || (b && (b.status === 'PENDING_PAYMENT' || b.refund === 'PENDING'));

  // The saga runs in the background, so keep asking while something is still changing.
  useEffect(() => {
    if (!waiting) return;
    const timer = setInterval(() => {
      setNow(Date.now());
      booking.reload();
    }, 1000);
    return () => clearInterval(timer);
  }, [waiting, booking.reload]);

  useEffect(() => {
    if (b && b.status !== 'PENDING_PAYMENT') setPaying(null);
  }, [b]);

  /** The payment is created from an event, so it may not exist for the first moment. */
  async function pay(outcome: 'SUCCESS' | 'FAILURE') {
    setPaying(outcome);
    setError(null);
    for (let attempt = 0; ; attempt++) {
      try {
        await api<Payment>(`/api/v1/payments/${id}/confirm`, { method: 'POST', body: { outcome } });
        booking.reload();
        return;
      } catch (e) {
        if (e instanceof ApiError && e.status === 404 && attempt < 10) {
          await sleep(500);
          continue;
        }
        setError(e);
        setPaying(null);
        booking.reload();
        return;
      }
    }
  }

  if (booking.error && !b) return <div className="page"><ErrorNote error={booking.error} onRetry={booking.reload} /></div>;
  if (!b) return <p className="page quiet">Đang tải…</p>;
  const left = new Date(b.expiresAt).getTime() - now;

  return (
    <div className="page booking-page">
      <h1>{heading(b)}</h1>
      <Ticket booking={b}>
        {b.status === 'PENDING_PAYMENT' && (
          <div className="pay">
            <p className={`timer ${left < 60_000 ? 'timer-low' : ''}`} aria-live="off">
              {left > 0 ? <>Còn <strong>{countdown(left)}</strong> để thanh toán</> : 'Hết giờ giữ ghế, đang nhả ghế…'}
            </p>
            <div className="pay-actions">
              <button type="button" className="button" disabled={paying !== null || left <= 0} onClick={() => pay('SUCCESS')}>
                {paying === 'SUCCESS' ? 'Đang thanh toán…' : `Thanh toán ${vnd(b.totalAmount)}`}
              </button>
              <button type="button" className="button button-quiet" disabled={paying !== null || left <= 0} onClick={() => pay('FAILURE')}>
                Giả lập thanh toán lỗi
              </button>
            </div>
            <p className="quiet small">Đây là cổng thanh toán mô phỏng, không có tiền thật nào được trừ.</p>
          </div>
        )}
      </Ticket>
      <ErrorNote error={error} />
      <p className="after">{explain(b)}</p>
      <p>
        <Link to="/tickets">Xem tất cả vé của tôi</Link>
      </p>
    </div>
  );
}

function heading(b: Booking): string {
  switch (b.status) {
    case 'PENDING_PAYMENT':
      return 'Ghế đã được giữ';
    case 'CONFIRMED':
      return 'Đặt vé thành công';
    case 'PAYMENT_FAILED':
      return 'Thanh toán không thành công';
    case 'EXPIRED':
      return 'Đã hết giờ giữ ghế';
    case 'CANCELLED':
      return 'Suất chiếu đã bị hủy';
  }
}

function explain(b: Booking): string {
  if (b.refund === 'PENDING') return 'Tiền của bạn đang được hoàn lại.';
  if (b.refund === 'REFUNDED') return `Đã hoàn lại ${vnd(b.totalAmount)}.`;
  switch (b.status) {
    case 'CONFIRMED':
      return 'Email vé đã được gửi. Đưa mã vé cho nhân viên khi vào rạp.';
    case 'PAYMENT_FAILED':
    case 'EXPIRED':
      return 'Ghế đã được nhả cho người khác. Bạn có thể chọn lại ghế.';
    case 'CANCELLED':
      return 'Ghế đã được nhả.';
    default:
      return '';
  }
}
