import { Link } from 'react-router';
import { minutesLabel, releaseLabel } from '../format';
import type { Movie } from '../types';
import { AgeBadge } from './AgeBadge';
import { Poster } from './Poster';
import { TrailerButton } from './Trailer';

export function MovieCard({ movie, genres }: { movie: Movie; genres: string }) {
  const soon = movie.status === 'COMING_SOON';
  return (
    <article className="movie-card">
      <div className="movie-card-art">
        <Poster movie={movie} />
        <AgeBadge rating={movie.ageRating} />
        <div className="movie-card-actions">
          <Link to={`/movies/${movie.id}#lich-chieu`} className="button button-red">
            {soon ? 'Xem lịch' : 'Mua vé'}
          </Link>
          {movie.trailerUrl ? (
            <TrailerButton movie={movie} />
          ) : (
            <Link to={`/movies/${movie.id}`} className="button button-light">
              Chi tiết
            </Link>
          )}
        </div>
      </div>
      <h3 className="movie-card-title">
        <Link to={`/movies/${movie.id}`}>
          {movie.title} ({movie.ageRating})
        </Link>
      </h3>
      <dl className="facts">
        <div>
          <dt>Thể loại:</dt>
          <dd>{genres || 'Đang cập nhật'}</dd>
        </div>
        <div>
          <dt>Thời lượng:</dt>
          <dd>{minutesLabel(movie.durationMinutes)}</dd>
        </div>
        {soon && (
          <div>
            <dt>Khởi chiếu:</dt>
            <dd>{releaseLabel(movie.releaseDate)}</dd>
          </div>
        )}
      </dl>
    </article>
  );
}
