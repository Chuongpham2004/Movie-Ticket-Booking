import type { Tokens } from './types';

/** An error answer from the API, with the ID that finds the request in Kibana. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly correlationId: string | null,
    readonly fields: { field: string; message: string }[] = [],
  ) {
    super(message);
  }
}

const MESSAGES: Record<string, string> = {
  BAD_CREDENTIALS: 'Email hoặc mật khẩu không đúng.',
  EMAIL_TAKEN: 'Email này đã có tài khoản.',
  CAPTCHA_FAILED: 'Bước xác minh chưa đạt. Hoàn thành ô xác minh rồi thử lại.',
  CAPTCHA_UNAVAILABLE: 'Chưa kiểm tra được bước xác minh lúc này. Thử lại sau ít phút.',
  SEAT_TAKEN: 'Có ghế vừa được người khác giữ. Hãy chọn ghế khác.',
  SHOWTIME_STARTED: 'Suất chiếu đã bắt đầu.',
  SHOWTIME_CANCELLED: 'Suất chiếu này đã bị hủy.',
  PAYMENT_EXPIRED: 'Đã hết thời gian thanh toán, ghế đã được nhả.',
  PAYMENT_CLOSED: 'Khoản thanh toán này đã được xử lý.',
  ROOM_OCCUPIED: 'Phòng đang có suất khác vào giờ đó, tính cả 15 phút dọn phòng.',
  MOVIE_ENDED: 'Phim đã ngừng chiếu.',
  PRICES_MISMATCH: 'Cần nhập giá cho mỗi loại ghế của phòng.',
  UPSTREAM_UNAVAILABLE: 'Một dịch vụ đang tạm ngừng. Thử lại sau ít phút.',
  VALIDATION_FAILED: 'Thông tin chưa hợp lệ.',
};

const SESSION_KEY = 'chieu-bong.refresh';
// Renew this long before expiry, so a token handed to Grafana still has minutes left.
const RENEW_BEFORE_MS = 5 * 60_000;

let accessToken: string | null = null;
let expiresAt = 0;
let renewing: Promise<boolean> | null = null;
const listeners = new Set<() => void>();

export function onSessionChange(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function hasSession(): boolean {
  return localStorage.getItem(SESSION_KEY) !== null;
}

export function startSession(tokens: Tokens): void {
  accessToken = tokens.accessToken;
  expiresAt = Date.now() + tokens.expiresIn * 1000;
  localStorage.setItem(SESSION_KEY, tokens.refreshToken);
}

export function endSession(): void {
  accessToken = null;
  expiresAt = 0;
  localStorage.removeItem(SESSION_KEY);
  listeners.forEach((l) => l());
}

/** A refresh token works once, so concurrent callers share one renewal. */
function renew(): Promise<boolean> {
  renewing ??= (async () => {
    const refreshToken = localStorage.getItem(SESSION_KEY);
    if (!refreshToken) return false;
    const response = await fetch('/api/v1/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken }),
    });
    if (!response.ok) {
      if (response.status === 401 || response.status === 400) endSession();
      return false;
    }
    startSession((await response.json()) as Tokens);
    return true;
  })().finally(() => {
    renewing = null;
  });
  return renewing;
}

async function token(): Promise<string | null> {
  if (accessToken && Date.now() < expiresAt - RENEW_BEFORE_MS) return accessToken;
  if (!hasSession()) return null;
  await renew();
  return accessToken;
}

interface Options {
  method?: string;
  body?: unknown;
  headers?: Record<string, string>;
  auth?: boolean;
}

export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const send = async (bearer: string | null) => {
    const headers: Record<string, string> = { Accept: 'application/json', ...options.headers };
    if (options.body !== undefined) headers['Content-Type'] = 'application/json';
    if (bearer) headers.Authorization = `Bearer ${bearer}`;
    return fetch(path, {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    });
  };

  const useAuth = options.auth ?? true;
  let response = await send(useAuth ? await token() : null);
  if (response.status === 401 && useAuth && hasSession() && (await renew())) {
    response = await send(accessToken);
  }
  if (!response.ok) throw await toError(response);
  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}

async function toError(response: Response): Promise<ApiError> {
  const correlationId = response.headers.get('X-Correlation-ID');
  let body: { code?: string; detail?: string; errors?: { field: string; message: string }[] } = {};
  try {
    body = await response.json();
  } catch {
    // Nginx answers some errors with HTML.
  }
  const code = body.code ?? `HTTP_${response.status}`;
  const fallback =
    response.status === 429
      ? 'Bạn thao tác quá nhanh. Đợi vài giây rồi thử lại.'
      : response.status >= 500
        ? 'Hệ thống đang gặp sự cố. Thử lại sau ít phút.'
        : response.status === 403
          ? 'Tài khoản của bạn không có quyền làm việc này.'
          : (body.detail ?? 'Yêu cầu không thực hiện được.');
  return new ApiError(response.status, code, MESSAGES[code] ?? fallback, correlationId, body.errors);
}

/** A new key per attempt to book; resending the same key returns the same booking. */
export function idempotencyKey(): string {
  return crypto.randomUUID();
}
