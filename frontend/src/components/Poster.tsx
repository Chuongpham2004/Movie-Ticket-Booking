import type { Movie } from '../types';

// Flat colours of old screen-printed posters, picked from the title so a film keeps its colour.
const INKS = [
  ['#1e2a5e', '#e4eee6'],
  ['#c81d35', '#f3f8f3'],
  ['#2f6f9f', '#f3f8f3'],
  ['#e2a62a', '#1e2a5e'],
  ['#3d6b4f', '#f3f8f3'],
  ['#7a2e4d', '#f3f8f3'],
];

export function inkFor(title: string) {
  let hash = 0;
  for (const ch of title) hash = (hash * 31 + ch.codePointAt(0)!) >>> 0;
  return INKS[hash % INKS.length];
}

export function Poster({ movie, size = 'normal' }: { movie: Pick<Movie, 'title' | 'ageRating'>; size?: 'small' | 'normal' | 'large' }) {
  const [paper, ink] = inkFor(movie.title);
  return (
    <div className={`poster poster-${size}`} style={{ background: paper, color: ink }} aria-hidden="true">
      <span className="poster-title">{movie.title}</span>
      <span className="poster-age">{movie.ageRating}</span>
    </div>
  );
}
