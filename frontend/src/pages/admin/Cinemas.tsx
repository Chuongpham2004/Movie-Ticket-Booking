import { useState, type FormEvent } from 'react';
import { api } from '../../api';
import { ErrorNote } from '../../components/ErrorNote';
import { SEAT_TYPE_LABEL } from '../../format';
import type { Cinema, RoomRowInput, SeatType } from '../../types';
import { useLoad } from '../../useLoad';

export function Cinemas() {
  const cinemas = useLoad(() => api<Cinema[]>('/api/v1/cinemas', { auth: false }), []);
  const [adding, setAdding] = useState(false);
  const [roomFor, setRoomFor] = useState<Cinema | null>(null);

  return (
    <section>
      <div className="section-head">
        <h1>Rạp và phòng</h1>
        <button type="button" className="button button-small" onClick={() => setAdding(true)}>Thêm rạp</button>
      </div>
      {adding && <CinemaForm onDone={(saved) => { setAdding(false); if (saved) cinemas.reload(); }} />}
      {roomFor && <RoomForm cinema={roomFor} onDone={(saved) => { setRoomFor(null); if (saved) cinemas.reload(); }} />}
      <ErrorNote error={cinemas.error} onRetry={cinemas.reload} />
      {cinemas.data?.length === 0 && <p className="quiet">Chưa có rạp nào. Thêm rạp đầu tiên để xếp suất chiếu.</p>}
      <div className="cinema-list">
        {cinemas.data?.map((c) => (
          <article key={c.id} className="cinema-card">
            <h2>{c.name}</h2>
            <p className="quiet">{c.address}, {c.city}</p>
            {c.rooms.length === 0 ? (
              <p className="quiet small">Chưa có phòng.</p>
            ) : (
              <ul className="rooms">
                {c.rooms.map((r) => <li key={r.id}>{r.name} <span className="quiet">{r.seatCount} ghế</span></li>)}
              </ul>
            )}
            <button type="button" className="link-button" onClick={() => setRoomFor(c)}>Thêm phòng</button>
          </article>
        ))}
      </div>
    </section>
  );
}

function CinemaForm({ onDone }: { onDone(saved: boolean): void }) {
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true);
    try {
      await api('/api/v1/cinemas', { method: 'POST', body: Object.fromEntries(form) });
      onDone(true);
    } catch (err) {
      setError(err);
      setBusy(false);
    }
  }
  return (
    <form className="form form-grid panel" onSubmit={submit}>
      <h2 className="form-wide">Thêm rạp</h2>
      <label>Tên rạp<input name="name" required maxLength={100} /></label>
      <label>Thành phố<input name="city" required maxLength={100} defaultValue="Hà Nội" /></label>
      <label className="form-wide">Địa chỉ<input name="address" required maxLength={300} /></label>
      <div className="form-wide">
        <ErrorNote error={error} />
        <div className="dialog-actions">
          <button type="button" className="button button-quiet" onClick={() => onDone(false)}>Bỏ qua</button>
          <button className="button" disabled={busy}>Thêm rạp</button>
        </div>
      </div>
    </form>
  );
}

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';

function RoomForm({ cinema, onDone }: { cinema: Cinema; onDone(saved: boolean): void }) {
  const [rows, setRows] = useState<RoomRowInput[]>([
    { label: 'A', seats: 10, type: 'STANDARD' },
    { label: 'B', seats: 10, type: 'STANDARD' },
    { label: 'C', seats: 10, type: 'VIP' },
  ]);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const update = (i: number, change: Partial<RoomRowInput>) => setRows(rows.map((r, j) => (j === i ? { ...r, ...change } : r)));

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const name = String(new FormData(e.currentTarget).get('name'));
    setBusy(true);
    try {
      await api(`/api/v1/cinemas/${cinema.id}/rooms`, { method: 'POST', body: { name, rows } });
      onDone(true);
    } catch (err) {
      setError(err);
      setBusy(false);
    }
  }

  return (
    <form className="form panel" onSubmit={submit}>
      <h2>Thêm phòng cho {cinema.name}</h2>
      <label>Tên phòng<input name="name" required maxLength={50} defaultValue={`Phòng ${cinema.rooms.length + 1}`} /></label>
      <table className="table table-compact">
        <caption>Các hàng ghế, từ gần màn chiếu ra sau: {rows.reduce((n, r) => n + r.seats, 0)} ghế</caption>
        <thead><tr><th scope="col">Hàng</th><th scope="col">Số ghế</th><th scope="col">Loại</th><th scope="col"><span className="visually-hidden">Xóa</span></th></tr></thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={r.label}>
              <td>{r.label}</td>
              <td><input aria-label={`Số ghế hàng ${r.label}`} type="number" min={1} max={40} value={r.seats} onChange={(e) => update(i, { seats: Number(e.target.value) })} /></td>
              <td>
                <select aria-label={`Loại ghế hàng ${r.label}`} value={r.type} onChange={(e) => update(i, { type: e.target.value as SeatType })}>
                  {(['STANDARD', 'VIP', 'COUPLE'] as SeatType[]).map((t) => <option key={t} value={t}>{SEAT_TYPE_LABEL[t]}</option>)}
                </select>
              </td>
              <td>{i === rows.length - 1 && rows.length > 1 && <button type="button" className="link-button" onClick={() => setRows(rows.slice(0, -1))}>Bỏ hàng</button>}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {rows.length < 26 && (
        <button type="button" className="link-button" onClick={() => setRows([...rows, { label: LETTERS[rows.length], seats: rows[rows.length - 1].seats, type: 'STANDARD' }])}>
          Thêm hàng {LETTERS[rows.length]}
        </button>
      )}
      <ErrorNote error={error} />
      <div className="dialog-actions">
        <button type="button" className="button button-quiet" onClick={() => onDone(false)}>Bỏ qua</button>
        <button className="button" disabled={busy}>Thêm phòng</button>
      </div>
    </form>
  );
}
