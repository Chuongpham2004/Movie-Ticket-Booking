import { useState } from 'react';
import { Link } from 'react-router';
import { api } from '../api';
import { ErrorNote } from '../components/ErrorNote';
import { Poster } from '../components/Poster';
import { clock, minutesLabel, vnDate } from '../format';
import type { MoviePage, Showtime } from '../types';
import { useLoad } from '../useLoad';

export function Home() {
  const [title, setTitle] = useState('');
  const today = vnDate(new Date());
  const showtimes = useLoad(() => api<Showtime[]>(`/api/v1/showtimes?date=${today}`, { auth: false }), [today]);
  const nowShowing = useLoad(
    () => api<MoviePage>(`/api/v1/movies?status=NOW_SHOWING&size=50&title=${encodeURIComponent(title)}`, { auth: false }),
    [title],
  );
  const comingSoon = useLoad(() => api<MoviePage>('/api/v1/movies?status=COMING_SOON&size=20', { auth: false }), []);
  const upcoming = (showtimes.data ?? []).filter((s) => new Date(s.startsAt) > new Date()).slice(0, 8);

  return (
    <div className="page home">
      <section className="board" aria-labelledby="board-title">
        <h1 id="board-title">Suất chiếu tối nay và sắp tới</h1>
        {showtimes.error && <ErrorNote error={showtimes.error} onRetry={showtimes.reload} />}
        {!showtimes.loading && upcoming.length === 0 && !showtimes.error && (
          <p className="quiet">Hôm nay không còn suất nào. Chọn một phim bên dưới để xem lịch những ngày tới.</p>
        )}
        <ol className="board-list">
          {upcoming.map((s) => (
            <li key={s.id}>
              <Link to={`/showtimes/${s.id}`} className="board-row">
                <span className="board-time">{clock(s.startsAt)}</span>
                <span className="board-movie">{s.movieTitle}</span>
                <span className="board-where">
                  {s.cinemaName}, {s.roomName}
                </span>
              </Link>
            </li>
          ))}
        </ol>
      </section>

      <section aria-labelledby="now-title">
        <div className="section-head">
          <h2 id="now-title">Đang chiếu</h2>
          <label className="search">
            <span className="visually-hidden">Tìm phim theo tên</span>
            <input type="search" placeholder="Tìm theo tên phim" value={title} onChange={(e) => setTitle(e.target.value)} />
          </label>
        </div>
        {nowShowing.error && <ErrorNote error={nowShowing.error} onRetry={nowShowing.reload} />}
        {nowShowing.data?.items.length === 0 && (
          <p className="quiet">{title ? `Không có phim nào tên giống "${title}".` : 'Chưa có phim nào đang chiếu.'}</p>
        )}
        <ul className="poster-grid">
          {nowShowing.data?.items.map((m) => (
            <li key={m.id}>
              <Link to={`/movies/${m.id}`} className="poster-link">
                <Poster movie={m} />
                <span className="poster-caption">
                  <strong>{m.title}</strong>
                  <span>{minutesLabel(m.durationMinutes)}</span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </section>

      {comingSoon.data && comingSoon.data.items.length > 0 && (
        <section aria-labelledby="soon-title">
          <h2 id="soon-title">Sắp chiếu</h2>
          <ul className="poster-grid poster-grid-small">
            {comingSoon.data.items.map((m) => (
              <li key={m.id}>
                <Link to={`/movies/${m.id}`} className="poster-link">
                  <Poster movie={m} />
                  <span className="poster-caption">
                    <strong>{m.title}</strong>
                    <span>Khởi chiếu {new Date(`${m.releaseDate}T00:00:00Z`).toLocaleDateString('vi-VN', { timeZone: 'UTC' })}</span>
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
