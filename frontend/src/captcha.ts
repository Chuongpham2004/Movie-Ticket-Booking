import { useEffect, useRef, useState } from 'react';
import { api } from './api';
import { useLoad } from './useLoad';

// Cloudflare Turnstile, loaded only on the pages that need it.
interface Turnstile {
  render(box: HTMLElement, options: Record<string, unknown>): string;
  reset(widget: string): void;
  remove(widget: string): void;
}
declare global {
  interface Window {
    turnstile?: Turnstile;
  }
}

const SCRIPT = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit';
let loading: Promise<Turnstile> | null = null;

function loadTurnstile(): Promise<Turnstile> {
  loading ??= new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = SCRIPT;
    script.async = true;
    script.onload = () => (window.turnstile ? resolve(window.turnstile) : reject(new Error('Turnstile did not start')));
    script.onerror = () => {
      loading = null;
      reject(new Error('Không tải được ô xác minh. Kiểm tra kết nối rồi tải lại trang.'));
    };
    document.head.append(script);
  });
  return loading;
}

/**
 * The captcha for one form. When the server has none, `needed` is false and the form works as
 * before. A token works once and only for its action, so `reset` asks for a new one.
 */
export function useCaptcha(action: 'login' | 'register') {
  const settings = useLoad(() => api<{ siteKey: string | null }>('/api/v1/auth/captcha', { auth: false }), []);
  const box = useRef<HTMLDivElement>(null);
  const widget = useRef<string | null>(null);
  const [token, setToken] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const siteKey = settings.data?.siteKey ?? null;

  useEffect(() => {
    if (!siteKey || !box.current) return;
    let gone = false;
    loadTurnstile().then(
      (turnstile) => {
        if (gone || !box.current) return;
        widget.current = turnstile.render(box.current, {
          sitekey: siteKey,
          action,
          language: 'vi',
          theme: 'light',
          // The Vietnamese label is longer than the English one, so the widget takes the form's width.
          size: 'flexible',
          callback: (value: string) => setToken(value),
          'expired-callback': () => setToken(null),
          'error-callback': () => setToken(null),
        });
      },
      (err) => !gone && setError(err),
    );
    return () => {
      gone = true;
      if (widget.current) window.turnstile?.remove(widget.current);
      widget.current = null;
      setToken(null);
    };
  }, [siteKey, action]);

  return {
    box,
    token,
    needed: siteKey !== null,
    /** True once the form may be sent: settings known, and a token when one is needed. */
    ready: !settings.loading && (siteKey === null || token !== null),
    error,
    reset() {
      setToken(null);
      if (widget.current) window.turnstile?.reset(widget.current);
    },
  };
}
