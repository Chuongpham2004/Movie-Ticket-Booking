import { useState, type FormEvent } from 'react';
import { api } from '../../api';
import { ErrorNote } from '../../components/ErrorNote';
import { minutesLabel } from '../../format';
import type { AgeRating, Genre, Movie, MovieInput, MoviePage, MovieStatus } from '../../types';
import { useLoad } from '../../useLoad';

const STATUS_LABEL: Record<MovieStatus, string> = {
  NOW_SHOWING: 'Đang chiếu',
  COMING_SOON: 'Sắp chiếu',
  ENDED: 'Ngừng chiếu',
};
const AGES: AgeRating[] = ['P', 'K', 'T13', 'T16', 'T18'];

export function Movies() {
  const movies = useLoad(async () => {
    const pages = await Promise.all(
      (Object.keys(STATUS_LABEL) as MovieStatus[]).map((s) => api<MoviePage>(`/api/v1/movies?status=${s}&size=100`, { auth: false })),
    );
    return pages.flatMap((p) => p.items);
  }, []);
  const genres = useLoad(() => api<Genre[]>('/api/v1/genres', { auth: false }), []);
  const [editing, setEditing] = useState<Movie | 'new' | null>(null);

  return (
    <section>
      <div className="section-head">
        <h1>Phim</h1>
        <button type="button" className="button button-small" onClick={() => setEditing('new')}>Thêm phim</button>
      </div>
      {editing && (
        <MovieForm
          movie={editing === 'new' ? null : editing}
          genres={genres.data ?? []}
          onDone={(saved) => {
            setEditing(null);
            if (saved) movies.reload();
          }}
        />
      )}
      <ErrorNote error={movies.error} onRetry={movies.reload} />
      {movies.data && (
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Tên phim</th>
              <th scope="col">Thời lượng</th>
              <th scope="col">Độ tuổi</th>
              <th scope="col">Khởi chiếu</th>
              <th scope="col">Trạng thái</th>
              <th scope="col"><span className="visually-hidden">Thao tác</span></th>
            </tr>
          </thead>
          <tbody>
            {movies.data.map((m) => (
              <tr key={m.id}>
                <td>{m.title}</td>
                <td>{minutesLabel(m.durationMinutes)}</td>
                <td>{m.ageRating}</td>
                <td className="num">{m.releaseDate.split('-').reverse().join('/')}</td>
                <td><span className={`tag ${m.status === 'NOW_SHOWING' ? 'tag-blue' : ''}`}>{STATUS_LABEL[m.status]}</span></td>
                <td><button type="button" className="link-button" onClick={() => setEditing(m)}>Sửa</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

function MovieForm({ movie, genres, onDone }: { movie: Movie | null; genres: Genre[]; onDone(saved: boolean): void }) {
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const body: MovieInput = {
      title: String(form.get('title')),
      description: String(form.get('description')),
      durationMinutes: Number(form.get('durationMinutes')),
      ageRating: form.get('ageRating') as AgeRating,
      releaseDate: String(form.get('releaseDate')),
      status: form.get('status') as MovieStatus,
      genres: form.getAll('genres').map(String),
      posterUrl: String(form.get('posterUrl')).trim() || null,
      trailerUrl: String(form.get('trailerUrl')).trim() || null,
    };
    if (body.genres.length === 0) {
      setError(new Error('Chọn ít nhất một thể loại.'));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(movie ? `/api/v1/movies/${movie.id}` : '/api/v1/movies', { method: movie ? 'PUT' : 'POST', body });
      onDone(true);
    } catch (err) {
      setError(err);
      setBusy(false);
    }
  }

  return (
    <form className="form form-grid panel" onSubmit={submit}>
      <h2 className="form-wide">{movie ? `Sửa "${movie.title}"` : 'Thêm phim'}</h2>
      <label className="form-wide">
        Tên phim
        <input name="title" required maxLength={200} defaultValue={movie?.title} />
      </label>
      <label>
        Thời lượng (phút)
        <input name="durationMinutes" type="number" min={1} max={600} required defaultValue={movie?.durationMinutes ?? 120} />
      </label>
      <label>
        Độ tuổi
        <select name="ageRating" defaultValue={movie?.ageRating ?? 'T13'}>
          {AGES.map((a) => <option key={a}>{a}</option>)}
        </select>
      </label>
      <label>
        Ngày khởi chiếu
        <input name="releaseDate" type="date" required defaultValue={movie?.releaseDate} />
      </label>
      <label>
        Trạng thái
        <select name="status" defaultValue={movie?.status ?? 'NOW_SHOWING'}>
          {(Object.keys(STATUS_LABEL) as MovieStatus[]).map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
      </label>
      <fieldset className="form-wide checks">
        <legend>Thể loại</legend>
        {genres.map((g) => (
          <label key={g.code}>
            <input type="checkbox" name="genres" value={g.code} defaultChecked={movie?.genres.includes(g.code)} /> {g.name}
          </label>
        ))}
      </fieldset>
      <label className="form-wide">
        Ảnh poster <small>Đường dẫn https tới ảnh dọc, tỉ lệ 2:3. Để trống thì dùng poster chữ.</small>
        <input name="posterUrl" type="url" pattern="https://.+" maxLength={1000} placeholder="https://…/poster.jpg" defaultValue={movie?.posterUrl ?? ''} />
      </label>
      <label className="form-wide">
        Trailer <small>Đường dẫn YouTube, dạng youtube.com/watch?v=… hoặc youtu.be/…</small>
        <input name="trailerUrl" type="url" pattern="https://(www\.youtube\.com/watch\?v=|youtu\.be/)[A-Za-z0-9_\-]{11}" placeholder="https://www.youtube.com/watch?v=…" defaultValue={movie?.trailerUrl ?? ''} />
      </label>
      <label className="form-wide">
        Mô tả
        <textarea name="description" rows={4} maxLength={5000} defaultValue={movie?.description} />
      </label>
      <div className="form-wide">
        <ErrorNote error={error} />
        <div className="dialog-actions">
          <button type="button" className="button button-quiet" onClick={() => onDone(false)}>Bỏ qua</button>
          <button className="button" disabled={busy}>{busy ? 'Đang lưu…' : movie ? 'Lưu thay đổi' : 'Thêm phim'}</button>
        </div>
      </div>
    </form>
  );
}
