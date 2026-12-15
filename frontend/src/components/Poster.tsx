import { useState } from 'react';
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

type PosterMovie = Pick<Movie, 'title' | 'ageRating' | 'posterUrl'>;

/** The film's poster image, or a printed one with its title when there is none or it fails to load. */
export function Poster({ movie, size = 'normal' }: { movie: PosterMovie; size?: 'small' | 'normal' | 'large' }) {
  const [broken, setBroken] = useState<string | null>(null);
  const [paper, ink] = inkFor(movie.title);
  const image = movie.posterUrl && broken !== movie.posterUrl ? movie.posterUrl : null;
  return (
    <div className={`poster poster-${size}${image ? ' poster-image' : ''}`} style={{ background: paper, color: ink }} aria-hidden="true">
      {image ? (
        <img src={image} alt="" loading="lazy" decoding="async" referrerPolicy="no-referrer" onError={() => setBroken(image)} />
      ) : (
        <span className="poster-title">{movie.title}</span>
      )}
      <span className="poster-age">{movie.ageRating}</span>
    </div>
  );
}
