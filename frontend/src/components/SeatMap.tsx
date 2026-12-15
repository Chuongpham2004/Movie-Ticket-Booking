import { SEAT_TYPE_LABEL, vnd } from '../format';
import { toRows } from '../seats';
import type { Seat } from '../types';

/** The room seen from the back: screen at the top, row letters on both sides. */
export function SeatMap({ seats, selected, onToggle }: { seats: Seat[]; selected: string[]; onToggle(seat: Seat): void }) {
  const rows = toRows(seats);
  return (
    <div className="seat-map">
      <div className="screen" aria-hidden="true">
        <span>Màn chiếu</span>
      </div>
      <div className="rows" role="group" aria-label="Sơ đồ ghế">
        {rows.map((row) => (
          <div className="row" key={row.label}>
            <span className="row-label" aria-hidden="true">{row.label}</span>
            <div className="row-seats">
              {row.seats.map((seat) => {
                const isSelected = selected.includes(seat.seatId);
                const state = isSelected ? 'selected' : seat.available ? 'free' : 'taken';
                return (
                  <button
                    key={seat.seatId}
                    type="button"
                    className={`seat seat-${seat.type.toLowerCase()} seat-${state}`}
                    aria-pressed={isSelected}
                    disabled={!seat.available && !isSelected}
                    aria-label={`Ghế ${seat.label}, ${SEAT_TYPE_LABEL[seat.type]}, ${vnd(seat.price)}${seat.available ? '' : ', đã có người'}`}
                    onClick={() => onToggle(seat)}
                  >
                    {seat.label.replace(/^\D+/, '')}
                  </button>
                );
              })}
            </div>
            <span className="row-label" aria-hidden="true">{row.label}</span>
          </div>
        ))}
      </div>
      <ul className="legend" aria-label="Chú thích">
        <li><span className="seat seat-standard seat-free" /> Ghế thường</li>
        {seats.some((s) => s.type === 'VIP') && <li><span className="seat seat-vip seat-free" /> VIP</li>}
        {seats.some((s) => s.type === 'COUPLE') && <li><span className="seat seat-couple seat-free" /> Ghế đôi</li>}
        <li><span className="seat seat-standard seat-selected" /> Bạn đang chọn</li>
        <li><span className="seat seat-standard seat-taken" /> Đã có người</li>
      </ul>
    </div>
  );
}
