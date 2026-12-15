import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import { minutesLabel, releaseLabel } from '../format';
import type { Movie } from '../types';
import { AgeBadge } from './AgeBadge';
import { inkFor, Poster } from './Poster';
import { TrailerButton } from './Trailer';

const EVERY_MS = 6000;

/** The films on show, one at a time. It stops turning while a visitor points at it or works inside it. */
export function Banner({ movies, genres }: { movies: Movie[]; genres: (codes: string[]) => string }) {
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const count = movies.length;

  useEffect(() => {
    if (paused || count < 2 || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const timer = window.setInterval(() => setIndex((i) => (i + 1) % count), EVERY_MS);
    return () => window.clearInterval(timer);
  }, [paused, count]);

  if (count === 0) return null;
  const m = movies[index % count];
  const [paper] = inkFor(m.title);
  const go = (step: number) => setIndex((i) => (i + step + count) % count);

  return (
    <section
      className="banner"
      aria-roledescription="băng chuyền"
      aria-label="Phim nổi bật"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocus={() => setPaused(true)}
      onBlur={() => setPaused(false)}
    >
      {/* The slide is a darker shade of the poster, so the poster stands out on it. */}
      <div
        className="banner-slide"
        style={{ background: `color-mix(in srgb, ${paper} 55%, #0d1330)`, color: '#fff' }} aria-live={paused ? 'polite' : 'off'}>
        {m.posterUrl && <img className="banner-backdrop" src={m.posterUrl} alt="" referrerPolicy="no-referrer" />}
        <div className="banner-text">
          <p className="banner-kicker">
            {m.status === 'COMING_SOON' ? `Khởi chiếu ${releaseLabel(m.releaseDate)}` : 'Đang chiếu tại rạp'}
          </p>
          <h2 className="banner-title">{m.title}</h2>
          <p className="banner-facts">
            <AgeBadge rating={m.ageRating} />
            <span>{minutesLabel(m.durationMinutes)}</span>
            <span>{genres(m.genres)}</span>
          </p>
          <div className="banner-actions">
            <Link to={`/movies/${m.id}#lich-chieu`} className="button button-red">
              Mua vé
            </Link>
            <TrailerButton movie={m} className="button button-outline" />
            <Link to={`/movies/${m.id}`} className="button button-outline">
              Xem chi tiết
            </Link>
          </div>
        </div>
        <div className="banner-poster">
          <Poster movie={m} size="large" />
        </div>
      </div>
      {count > 1 && (
        <div className="banner-controls">
          <button type="button" className="banner-arrow" onClick={() => go(-1)} aria-label="Phim trước">
            ‹
          </button>
          <div className="banner-dots">
            {movies.map((movie, i) => (
              <button
                key={movie.id}
                type="button"
                aria-label={`Phim ${i + 1}: ${movie.title}`}
                aria-current={i === index % count}
                onClick={() => setIndex(i)}
              />
            ))}
          </div>
          <button type="button" className="banner-arrow" onClick={() => go(1)} aria-label="Phim sau">
            ›
          </button>
        </div>
      )}
    </section>
  );
}
