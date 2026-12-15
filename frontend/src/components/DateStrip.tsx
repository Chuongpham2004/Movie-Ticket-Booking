import { dayTab } from '../format';

export function DateStrip({ days, value, onChange }: { days: string[]; value: string; onChange: (day: string) => void }) {
  return (
    <div className="date-strip" role="tablist" aria-label="Ngày chiếu">
      {days.map((d) => {
        const tab = dayTab(d, days[0]);
        return (
          <button key={d} type="button" role="tab" aria-selected={d === value} onClick={() => onChange(d)}>
            <span>{tab.top}</span>
            <strong>{tab.bottom}</strong>
          </button>
        );
      })}
    </div>
  );
}
