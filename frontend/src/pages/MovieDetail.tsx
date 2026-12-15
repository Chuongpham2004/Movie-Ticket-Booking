import { useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router';
import { api } from '../api';
import { AgeBadge } from '../components/AgeBadge';
import { DateStrip } from '../components/DateStrip';
import { ErrorNote } from '../components/ErrorNote';
import { Poster } from '../components/Poster';
import { SectionTitle } from '../components/SectionTitle';
import { ShowtimeTimes } from '../components/ShowtimeTimes';
import { TrailerButton } from '../components/Trailer';
import { AGE_LABEL, minutesLabel, nextDays, releaseLabel } from '../format';
import { useGenreNames } from '../genres';
import type { Movie, Showtime } from '../types';
import { useLoad } from '../useLoad';

const LIST_NAME: Record<Movie['status'], string> = {
  NOW_SHOWING: 'Phim đang chiếu',
  COMING_SOON: 'Phim sắp chiếu',
  ENDED: 'Phim đã chiếu',
};

export function MovieDetail() {
  const { id = '' } = useParams();
  const { hash } = useLocation();
  const days = nextDays(7);
  const [date, setDate] = useState(days[0]);
  const genres = useGenreNames();
  const movie = useLoad(() => api<Movie>(`/api/v1/movies/${id}`, { auth: false }), [id]);
  const showtimes = useLoad(
    () => api<Showtime[]>(`/api/v1/showtimes?movieId=${id}&date=${date}`, { auth: false }),
    [id, date],
  );
  const loaded = Boolean(movie.data);

  // "Mua vé" links here with #lich-chieu; the section exists only once the film has loaded.
  useEffect(() => {
    if (loaded && hash === '#lich-chieu') document.getElementById('lich-chieu')?.scrollIntoView();
  }, [loaded, hash]);

  if (movie.error) return <div className="page"><ErrorNote error={movie.error} onRetry={movie.reload} /></div>;
  if (!movie.data) return <p className="page quiet">Đang tải…</p>;
  const m = movie.data;

  return (
    <div className="page movie">
      <nav className="breadcrumb" aria-label="Vị trí">
        <Link to="/">{LIST_NAME[m.status]}</Link>
        <span aria-hidden="true">/</span>
        <span aria-current="page">{m.title}</span>
      </nav>
      <div className="movie-head">
        <div className="movie-poster">
          <Poster movie={m} size="large" />
          <AgeBadge rating={m.ageRating} />
        </div>
        <div>
          <h1 className="movie-title">
            {m.title} ({m.ageRating})
          </h1>
          <p className="movie-description">{m.description}</p>
          <dl className="facts facts-wide">
            <div>
              <dt>Thể loại:</dt>
              <dd>{genres(m.genres) || 'Đang cập nhật'}</dd>
            </div>
            <div>
              <dt>Khởi chiếu:</dt>
              <dd>{releaseLabel(m.releaseDate)}</dd>
            </div>
            <div>
              <dt>Thời lượng:</dt>
              <dd>{minutesLabel(m.durationMinutes)}</dd>
            </div>
            <div>
              <dt>Độ tuổi:</dt>
              <dd>
                {m.ageRating}, {AGE_LABEL[m.ageRating].toLowerCase()}
              </dd>
            </div>
          </dl>
          <div className="movie-actions">
            <a href="#lich-chieu" className="button button-red">
              Mua vé
            </a>
            <TrailerButton movie={m} className="button" />
          </div>
        </div>
      </div>

      <section id="lich-chieu" aria-labelledby="schedule-title">
        <SectionTitle>
          <h2 id="schedule-title">Lịch chiếu</h2>
        </SectionTitle>
        <DateStrip days={days} value={date} onChange={setDate} />
        {showtimes.error && <ErrorNote error={showtimes.error} onRetry={showtimes.reload} />}
        {showtimes.data?.length === 0 && <p className="quiet empty">Ngày này chưa có suất chiếu. Chọn một ngày khác.</p>}
        <ShowtimeTimes showtimes={showtimes.data ?? []} />
      </section>
    </div>
  );
}
