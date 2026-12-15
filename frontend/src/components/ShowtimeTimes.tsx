import { Link } from 'react-router';
import { clock } from '../format';
import type { Showtime } from '../types';

/** Time buttons grouped by cinema; a screening that has started can no longer be booked. */
export function ShowtimeTimes({ showtimes }: { showtimes: Showtime[] }) {
  const byCinema = new Map<string, Showtime[]>();
  for (const s of showtimes) byCinema.set(s.cinemaName, [...(byCinema.get(s.cinemaName) ?? []), s]);
  const now = new Date();
  return (
    <>
      {[...byCinema.entries()].map(([cinema, list]) => (
        <div key={cinema} className="cinema-times">
          {byCinema.size > 1 && <h3>{cinema}</h3>}
          <ul>
            {list.map((s) =>
              new Date(s.startsAt) <= now ? (
                <li key={s.id}>
                  <span className="time-button time-button-past" title="Suất này đã bắt đầu">
                    {clock(s.startsAt)}
                    <small>{s.roomName}</small>
                  </span>
                </li>
              ) : (
                <li key={s.id}>
                  <Link to={`/showtimes/${s.id}`} className="time-button" aria-label={`${clock(s.startsAt)}, ${s.roomName}, ${s.cinemaName}`}>
                    {clock(s.startsAt)}
                    <small>{s.roomName}</small>
                  </Link>
                </li>
              ),
            )}
          </ul>
        </div>
      ))}
    </>
  );
}
