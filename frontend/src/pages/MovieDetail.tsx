import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { api } from '../api';
import { ErrorNote } from '../components/ErrorNote';
import { Poster } from '../components/Poster';
import { AGE_LABEL, clock, dayTab, minutesLabel, nextDays } from '../format';
import type { Genre, Movie, Showtime } from '../types';
import { useLoad } from '../useLoad';

export function MovieDetail() {
  const { id = '' } = useParams();
  const days = nextDays(7);
  const [date, setDate] = useState(days[0]);
  const movie = useLoad(() => api<Movie>(`/api/v1/movies/${id}`, { auth: false }), [id]);
  const genres = useLoad(() => api<Genre[]>('/api/v1/genres', { auth: false }), []);
  const showtimes = useLoad(
    () => api<Showtime[]>(`/api/v1/showtimes?movieId=${id}&date=${date}`, { auth: false }),
    [id, date],
  );

  if (movie.error) return <div className="page"><ErrorNote error={movie.error} onRetry={movie.reload} /></div>;
  if (!movie.data) return <p className="page quiet">Đang tải…</p>;
  const m = movie.data;
  const genreName = (code: string) => genres.data?.find((g) => g.code === code)?.name ?? code;
  const byCinema = new Map<string, Showtime[]>();
  for (const s of showtimes.data ?? []) byCinema.set(s.cinemaName, [...(byCinema.get(s.cinemaName) ?? []), s]);

  return (
    <div className="page movie">
      <div className="movie-head">
        <Poster movie={m} size="large" />
        <div>
          <h1 className="movie-title">{m.title}</h1>
          <p className="movie-facts">
            {minutesLabel(m.durationMinutes)}, {m.genres.map(genreName).join(', ')}
          </p>
          <p className="movie-age">
            <strong>{m.ageRating}</strong> {AGE_LABEL[m.ageRating]}
          </p>
          <p className="movie-description">{m.description}</p>
        </div>
      </div>

      <section aria-labelledby="schedule-title">
        <h2 id="schedule-title">Lịch chiếu</h2>
        <div className="day-tabs" role="tablist" aria-label="Ngày chiếu">
          {days.map((d) => {
            const tab = dayTab(d, days[0]);
            return (
              <button key={d} type="button" role="tab" aria-selected={d === date} onClick={() => setDate(d)}>
                <span>{tab.top}</span>
                <strong>{tab.bottom}</strong>
              </button>
            );
          })}
        </div>
        {showtimes.error && <ErrorNote error={showtimes.error} onRetry={showtimes.reload} />}
        {showtimes.data?.length === 0 && <p className="quiet">Ngày này chưa có suất chiếu. Thử một ngày khác.</p>}
        {[...byCinema.entries()].map(([cinema, list]) => (
          <div key={cinema} className="cinema-times">
            <h3>{cinema}</h3>
            <ul>
              {list.map((s) => {
                const past = new Date(s.startsAt) <= new Date();
                return (
                  <li key={s.id}>
                    {past ? (
                      <span className="time-chip time-chip-past" title="Đã bắt đầu">{clock(s.startsAt)}</span>
                    ) : (
                      <Link to={`/showtimes/${s.id}`} className="time-chip">
                        {clock(s.startsAt)}
                        <small>{s.roomName}</small>
                      </Link>
                    )}
                  </li>
                );
              })}
            </ul>
          </div>
        ))}
      </section>
    </div>
  );
}
