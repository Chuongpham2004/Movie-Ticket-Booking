import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api } from '../../api';
import { ErrorNote } from '../../components/ErrorNote';
import { clock, dayTab, nextDays, SEAT_TYPE_LABEL, vnd, vnInstant } from '../../format';
import type { Cinema, MoviePage, Room, Showtime } from '../../types';
import { useLoad } from '../../useLoad';

export function Showtimes() {
  const days = nextDays(14);
  const [date, setDate] = useState(days[0]);
  const list = useLoad(() => api<Showtime[]>(`/api/v1/showtimes?date=${date}&includeCancelled=true`, { auth: false }), [date]);
  const [toCancel, setToCancel] = useState<Showtime | null>(null);

  return (
    <section>
      <h1>Suất chiếu</h1>
      <CreateShowtime date={date} onCreated={(created) => (created === date ? list.reload() : setDate(created))} />

      <h2>Lịch ngày {dayTab(date, days[0]).bottom}</h2>
      <div className="day-tabs day-tabs-small" role="tablist" aria-label="Ngày">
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
      <ErrorNote error={list.error} onRetry={list.reload} />
      {list.data?.length === 0 && <p className="quiet">Chưa có suất nào trong ngày này.</p>}
      {list.data && list.data.length > 0 && (
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Giờ</th>
              <th scope="col">Phim</th>
              <th scope="col">Rạp, phòng</th>
              <th scope="col">Giá</th>
              <th scope="col">Trạng thái</th>
              <th scope="col"><span className="visually-hidden">Thao tác</span></th>
            </tr>
          </thead>
          <tbody>
            {list.data.map((s) => {
              const started = new Date(s.startsAt) <= new Date();
              return (
                <tr key={s.id} className={s.status === 'CANCELLED' ? 'row-cancelled' : ''}>
                  <td className="num">{clock(s.startsAt)}–{clock(s.endsAt)}</td>
                  <td>{s.movieTitle}</td>
                  <td>{s.cinemaName}, {s.roomName}</td>
                  <td className="small">
                    {Object.entries(s.prices).map(([type, price]) => `${SEAT_TYPE_LABEL[type] ?? type} ${vnd(price)}`).join(', ')}
                  </td>
                  <td>{s.status === 'CANCELLED' ? <span className="tag tag-red">Đã hủy</span> : started ? <span className="tag">Đã chiếu</span> : <span className="tag tag-blue">Đang bán</span>}</td>
                  <td>
                    {s.status === 'SCHEDULED' && !started && (
                      <button type="button" className="link-button danger" onClick={() => setToCancel(s)}>
                        Hủy suất
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
      {toCancel && (
        <CancelDialog
          showtime={toCancel}
          onClose={(done) => {
            setToCancel(null);
            if (done) list.reload();
          }}
        />
      )}
    </section>
  );
}

function CancelDialog({ showtime, onClose }: { showtime: Showtime; onClose(done: boolean): void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  useEffect(() => dialog.current?.showModal(), []);

  async function cancel() {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/showtimes/${showtime.id}/cancel`, { method: 'POST' });
      onClose(true);
    } catch (e) {
      setError(e);
      setBusy(false);
    }
  }

  return (
    <dialog ref={dialog} className="dialog" onClose={() => onClose(false)} aria-labelledby="cancel-title">
      <h2 id="cancel-title">Hủy suất {clock(showtime.startsAt)} {showtime.movieTitle}?</h2>
      <p>
        Vé chưa thanh toán bị hủy ngay. Khách đã thanh toán được hoàn toàn bộ tiền và nhận email báo hủy.
        Phòng {showtime.roomName} trống lại để xếp suất khác. Không hoàn tác được.
      </p>
      <ErrorNote error={error} />
      <div className="dialog-actions">
        <button type="button" className="button button-quiet" onClick={() => onClose(false)} disabled={busy}>
          Giữ suất chiếu
        </button>
        <button type="button" className="button button-danger" onClick={cancel} disabled={busy}>
          {busy ? 'Đang hủy…' : 'Hủy suất và hoàn tiền'}
        </button>
      </div>
    </dialog>
  );
}

function CreateShowtime({ date, onCreated }: { date: string; onCreated(date: string): void }) {
  const movies = useLoad(async () => {
    const [now, soon] = await Promise.all([
      api<MoviePage>('/api/v1/movies?status=NOW_SHOWING&size=100', { auth: false }),
      api<MoviePage>('/api/v1/movies?status=COMING_SOON&size=100', { auth: false }),
    ]);
    return [...now.items, ...soon.items];
  }, []);
  const cinemas = useLoad(() => api<Cinema[]>('/api/v1/cinemas', { auth: false }), []);
  const [cinemaId, setCinemaId] = useState('');
  const [roomId, setRoomId] = useState('');
  const [room, setRoom] = useState<Room | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState<string | null>(null);

  useEffect(() => {
    setRoom(null);
    if (roomId) api<Room>(`/api/v1/rooms/${roomId}`, { auth: false }).then(setRoom, setError);
  }, [roomId]);

  const cinema = cinemas.data?.find((c) => c.id === cinemaId);
  const seatTypes = [...new Set(room?.seats.map((s) => s.type))].sort();

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const day = String(form.get('date'));
    setBusy(true);
    setError(null);
    setDone(null);
    try {
      const created = await api<Showtime>('/api/v1/showtimes', {
        method: 'POST',
        body: {
          movieId: form.get('movieId'),
          roomId,
          startsAt: vnInstant(day, String(form.get('time'))),
          prices: Object.fromEntries(seatTypes.map((t) => [t, Number(form.get(`price-${t}`))])),
        },
      });
      setDone(`Đã tạo suất ${clock(created.startsAt)} ${created.movieTitle}.`);
      onCreated(day);
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  }

  return (
    <details className="create">
      <summary>Thêm suất chiếu</summary>
      <form className="form form-grid" onSubmit={submit}>
        <label>
          Phim
          <select name="movieId" required defaultValue="">
            <option value="" disabled>Chọn phim</option>
            {movies.data?.map((m) => (
              <option key={m.id} value={m.id}>{m.title} ({m.durationMinutes} phút)</option>
            ))}
          </select>
        </label>
        <label>
          Rạp
          <select required value={cinemaId} onChange={(e) => { setCinemaId(e.target.value); setRoomId(''); }}>
            <option value="" disabled>Chọn rạp</option>
            {cinemas.data?.map((c) => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </select>
        </label>
        <label>
          Phòng
          <select required value={roomId} onChange={(e) => setRoomId(e.target.value)} disabled={!cinema}>
            <option value="" disabled>Chọn phòng</option>
            {cinema?.rooms.map((r) => (
              <option key={r.id} value={r.id}>{r.name} ({r.seatCount} ghế)</option>
            ))}
          </select>
        </label>
        <label>
          Ngày
          <input name="date" type="date" required defaultValue={date} key={date} />
        </label>
        <label>
          Giờ bắt đầu (giờ Việt Nam)
          <input name="time" type="time" required defaultValue="19:00" />
        </label>
        {seatTypes.map((t) => (
          <label key={t}>
            Giá ghế {SEAT_TYPE_LABEL[t]} (đồng)
            <input name={`price-${t}`} type="number" min={1000} max={10000000} step={1000} required defaultValue={t === 'STANDARD' ? 90000 : t === 'VIP' ? 120000 : 200000} />
          </label>
        ))}
        <div className="form-wide">
          <ErrorNote error={error} />
          {done && <p className="ok" role="status">{done}</p>}
          <button className="button" disabled={busy || !room}>{busy ? 'Đang tạo…' : 'Tạo suất chiếu'}</button>
        </div>
      </form>
    </details>
  );
}
