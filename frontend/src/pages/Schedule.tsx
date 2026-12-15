import { useState } from 'react';
import { Link } from 'react-router';
import { api } from '../api';
import { AgeBadge } from '../components/AgeBadge';
import { DateStrip } from '../components/DateStrip';
import { ErrorNote } from '../components/ErrorNote';
import { Poster } from '../components/Poster';
import { SectionTitle } from '../components/SectionTitle';
import { ShowtimeTimes } from '../components/ShowtimeTimes';
import { minutesLabel, nextDays } from '../format';
import { useGenreNames } from '../genres';
import type { Movie, Showtime } from '../types';
import { useLoad } from '../useLoad';

export function Schedule() {
  const days = nextDays(7);
  const [date, setDate] = useState(days[0]);
  const genres = useGenreNames();
  const schedule = useLoad(async () => {
    const showtimes = await api<Showtime[]>(`/api/v1/showtimes?date=${date}`, { auth: false });
    const ids = [...new Set(showtimes.map((s) => s.movieId))];
    const movies = await Promise.all(ids.map((id) => api<Movie>(`/api/v1/movies/${id}`, { auth: false })));
    return movies
      .map((movie) => ({ movie, showtimes: showtimes.filter((s) => s.movieId === movie.id) }))
      .sort((a, b) => a.showtimes[0].startsAt.localeCompare(b.showtimes[0].startsAt));
  }, [date]);

  return (
    <div className="page schedule">
      <SectionTitle>
        <h1>Lịch chiếu</h1>
      </SectionTitle>
      <DateStrip days={days} value={date} onChange={setDate} />
      {schedule.error && <ErrorNote error={schedule.error} onRetry={schedule.reload} />}
      {schedule.loading && !schedule.data && <p className="quiet">Đang tải lịch chiếu…</p>}
      {schedule.data?.length === 0 && <p className="quiet empty">Ngày này chưa có suất chiếu. Chọn một ngày khác.</p>}
      <ul className="schedule-list">
        {schedule.data?.map(({ movie, showtimes }) => (
          <li key={movie.id} className="schedule-row">
            <Link to={`/movies/${movie.id}`} className="schedule-poster" tabIndex={-1} aria-hidden="true">
              <Poster movie={movie} size="small" />
              <AgeBadge rating={movie.ageRating} />
            </Link>
            <div>
              <h2 className="schedule-title">
                <Link to={`/movies/${movie.id}`}>
                  {movie.title} ({movie.ageRating})
                </Link>
              </h2>
              <dl className="facts">
                <div>
                  <dt>Thể loại:</dt>
                  <dd>{genres(movie.genres) || 'Đang cập nhật'}</dd>
                </div>
                <div>
                  <dt>Thời lượng:</dt>
                  <dd>{minutesLabel(movie.durationMinutes)}</dd>
                </div>
              </dl>
              <ShowtimeTimes showtimes={showtimes} />
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
