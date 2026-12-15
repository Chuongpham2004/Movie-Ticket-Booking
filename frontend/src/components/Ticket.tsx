import type { ReactNode } from 'react';
import { clock, longDay, vnd } from '../format';
import type { Booking } from '../types';

export const STATUS_LABEL: Record<Booking['status'], string> = {
  PENDING_PAYMENT: 'Chờ thanh toán',
  CONFIRMED: 'Đã xác nhận',
  PAYMENT_FAILED: 'Thanh toán lỗi',
  EXPIRED: 'Hết hạn giữ ghế',
  CANCELLED: 'Suất chiếu bị hủy',
};

const REFUND_LABEL = { PENDING: 'Đang hoàn tiền', REFUNDED: 'Đã hoàn tiền' } as const;

/** A paper ticket: details on the left, a perforated stub with the code on the right. */
export function Ticket({ booking, children }: { booking: Booking; children?: ReactNode }) {
  const valid = booking.status === 'CONFIRMED';
  return (
    <article className={`ticket ticket-${booking.status.toLowerCase()}`}>
      <div className="ticket-body">
        <h3 className="ticket-movie">{booking.movieTitle}</h3>
        <dl className="ticket-facts">
          <div>
            <dt>Suất</dt>
            <dd>
              {clock(booking.startsAt)}, {longDay(booking.startsAt)}
            </dd>
          </div>
          <div>
            <dt>Rạp</dt>
            <dd>
              {booking.cinemaName}, {booking.roomName}
            </dd>
          </div>
          <div>
            <dt>Ghế</dt>
            <dd>{booking.seats.map((s) => s.label).join(', ')}</dd>
          </div>
          <div>
            <dt>Tổng</dt>
            <dd>{vnd(booking.totalAmount)}</dd>
          </div>
        </dl>
        {children}
      </div>
      <div className="ticket-stub">
        {valid ? (
          <>
            <span className="stub-label">Mã vé</span>
            <span className="stub-code">{booking.ticketCode}</span>
          </>
        ) : (
          <span className="stamp">{STATUS_LABEL[booking.status]}</span>
        )}
        {booking.refund && <span className="refund">{REFUND_LABEL[booking.refund]}</span>}
      </div>
    </article>
  );
}
