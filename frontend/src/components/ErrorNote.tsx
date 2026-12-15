import { ApiError } from '../api';

/** Says what went wrong and gives the ID to look the request up in Kibana. */
export function ErrorNote({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  if (!error) return null;
  const apiError = error instanceof ApiError ? error : null;
  const message = apiError?.message ?? 'Không kết nối được tới máy chủ.';
  return (
    <div className="error-note" role="alert">
      <p>{message}</p>
      {apiError?.fields.length ? (
        <ul>
          {apiError.fields.map((f) => (
            <li key={f.field}>
              {f.field}: {f.message}
            </li>
          ))}
        </ul>
      ) : null}
      {apiError?.correlationId && (
        <p className="trace">
          Mã truy vết <code>{apiError.correlationId}</code>
        </p>
      )}
      {onRetry && (
        <button type="button" className="link-button" onClick={onRetry}>
          Thử lại
        </button>
      )}
    </div>
  );
}
