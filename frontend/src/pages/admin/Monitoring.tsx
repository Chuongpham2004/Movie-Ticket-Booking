import { useEffect, useState } from 'react';
import { api } from '../../api';
import { ErrorNote } from '../../components/ErrorNote';

const DASHBOARDS = [
  { uid: 'cinema-overview', name: 'Tổng quan', about: 'Service nào đang chạy, cảnh báo, tỷ lệ lỗi, RAM, ổ đĩa, hạn chứng chỉ.' },
  { uid: 'cinema-services', name: 'Từng service', about: 'Request, thời gian phản hồi, heap và kết nối database của mỗi service.' },
  { uid: 'cinema-booking', name: 'Đặt vé và saga', about: 'Booking theo trạng thái, tranh ghế, hoàn tiền, sự kiện tồn đọng, email.' },
];
const RANGES = [
  { value: 'now-15m', name: '15 phút' },
  { value: 'now-1h', name: '1 giờ' },
  { value: 'now-6h', name: '6 giờ' },
  { value: 'now-24h', name: '24 giờ' },
];
// Shorter than the time the cookie is guaranteed to last, see api.ts.
const RENEW_MS = 3 * 60_000;

type State = 'opening' | 'ready' | 'unreachable';

export function Monitoring() {
  const [dashboard, setDashboard] = useState(DASHBOARDS[0]);
  const [range, setRange] = useState('now-1h');
  const [state, setState] = useState<State>('opening');
  const [error, setError] = useState<unknown>(null);

  // Trade the token for the cookie Nginx checks on /grafana/, and keep it fresh.
  useEffect(() => {
    let active = true;
    async function open() {
      try {
        await api('/api/v1/users/me/monitoring-session', { method: 'POST' });
        const health = await fetch('/grafana/api/health');
        if (active) {
          setError(null);
          setState(health.ok ? 'ready' : 'unreachable');
        }
      } catch (e) {
        if (active) setError(e);
      }
    }
    open();
    const timer = setInterval(open, RENEW_MS);
    return () => {
      active = false;
      clearInterval(timer);
    };
  }, []);

  const src = `/grafana/d/${dashboard.uid}/?orgId=1&kiosk&theme=light&refresh=10s&from=${range}&to=now`;
  return (
    <section className="monitoring">
      <div className="monitoring-head">
        <div>
          <h1>Hệ thống</h1>
          <p className="quiet">{dashboard.about} Số liệu thật từ Prometheus, tự cập nhật mỗi 10 giây.</p>
        </div>
        <a className="link-button" href={src.replace('&kiosk', '')} target="_blank" rel="noreferrer">
          Mở trong Grafana
        </a>
      </div>
      <div className="monitoring-controls">
        <div className="segmented" role="tablist" aria-label="Dashboard">
          {DASHBOARDS.map((d) => (
            <button key={d.uid} type="button" role="tab" aria-selected={d.uid === dashboard.uid} onClick={() => setDashboard(d)}>
              {d.name}
            </button>
          ))}
        </div>
        <label className="inline-field">
          Khoảng thời gian
          <select value={range} onChange={(e) => setRange(e.target.value)}>
            {RANGES.map((r) => (
              <option key={r.value} value={r.value}>{r.name}</option>
            ))}
          </select>
        </label>
      </div>
      <ErrorNote error={error} />
      {state === 'opening' && !error && <p className="quiet">Đang mở Grafana…</p>}
      {state === 'unreachable' && (
        <div className="notice">
          <p>Grafana chưa chạy hoặc không truy cập được.</p>
          <p className="small">
            Trên máy: <code>docker compose --env-file infra/compose/.env -f infra/monitoring/compose.yaml up -d</code>
          </p>
        </div>
      )}
      {state === 'ready' && <iframe key={src} className="grafana" src={src} title={`Grafana: ${dashboard.name}`} />}
    </section>
  );
}
