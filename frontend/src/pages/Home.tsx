import { useState } from 'react';
import { api } from '../api';
import { Banner } from '../components/Banner';
import { ErrorNote } from '../components/ErrorNote';
import { MovieCard } from '../components/MovieCard';
import { SectionTitle } from '../components/SectionTitle';
import { useGenreNames } from '../genres';
import type { MoviePage, MovieStatus } from '../types';
import { useLoad } from '../useLoad';

const TABS: { status: MovieStatus; label: string }[] = [
  { status: 'NOW_SHOWING', label: 'Phim đang chiếu' },
  { status: 'COMING_SOON', label: 'Phim sắp chiếu' },
];

export function Home() {
  const [status, setStatus] = useState<MovieStatus>('NOW_SHOWING');
  const [title, setTitle] = useState('');
  const genres = useGenreNames();
  const featured = useLoad(() => api<MoviePage>('/api/v1/movies?status=NOW_SHOWING&size=6', { auth: false }), []);
  const movies = useLoad(
    () => api<MoviePage>(`/api/v1/movies?status=${status}&size=48&title=${encodeURIComponent(title)}`, { auth: false }),
    [status, title],
  );

  return (
    <div className="page home">
      <Banner movies={featured.data?.items ?? []} genres={genres} />

      <SectionTitle>
        <div className="tabs" role="tablist" aria-label="Danh sách phim">
          {TABS.map((t, i) => (
            <span key={t.status} className="tab-wrap">
              {i > 0 && <span className="tab-star" aria-hidden="true">★</span>}
              <button
                type="button"
                role="tab"
                id={`tab-${t.status}`}
                aria-selected={status === t.status}
                aria-controls="movie-list"
                onClick={() => setStatus(t.status)}
              >
                {t.label}
              </button>
            </span>
          ))}
        </div>
      </SectionTitle>

      <div id="movie-list" role="tabpanel" aria-labelledby={`tab-${status}`}>
        <label className="search">
          <span className="visually-hidden">Tìm phim theo tên</span>
          <input type="search" placeholder="Tìm theo tên phim" value={title} onChange={(e) => setTitle(e.target.value)} />
        </label>
        {movies.error && <ErrorNote error={movies.error} onRetry={movies.reload} />}
        {movies.data?.items.length === 0 && (
          <p className="quiet empty">
            {title
              ? `Không có phim nào tên giống "${title}".`
              : status === 'NOW_SHOWING'
                ? 'Chưa có phim nào đang chiếu.'
                : 'Chưa có phim nào sắp chiếu.'}
          </p>
        )}
        <ul className="movie-grid">
          {movies.data?.items.map((m) => (
            <li key={m.id}>
              <MovieCard movie={m} genres={genres(m.genres)} />
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}
