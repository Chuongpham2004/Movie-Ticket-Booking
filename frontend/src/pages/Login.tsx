import { useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { api } from '../api';
import { useAuth } from '../auth';
import { useCaptcha } from '../captcha';
import { ErrorNote } from '../components/ErrorNote';

export function Login() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const from = (useLocation().state as { from?: string } | null)?.from;
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const captcha = useCaptcha('login');

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true);
    setError(null);
    try {
      const profile = await login(String(form.get('email')), String(form.get('password')), captcha.token);
      navigate(from ?? (profile.role === 'ADMIN' ? '/admin' : '/'), { replace: true });
    } catch (err) {
      setError(err);
      // The token has been used up, whatever the answer.
      captcha.reset();
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="page narrow">
      <h1>Đăng nhập</h1>
      <form className="form" onSubmit={submit}>
        <label>
          Email
          <input name="email" type="email" autoComplete="email" required />
        </label>
        <label>
          Mật khẩu
          <input name="password" type="password" autoComplete="current-password" required />
        </label>
        <div ref={captcha.box} className="captcha" />
        <ErrorNote error={error ?? captcha.error} />
        <button className="button" disabled={busy || !captcha.ready}>
          {busy ? 'Đang đăng nhập…' : 'Đăng nhập'}
        </button>
      </form>
      <p>
        Chưa có tài khoản? <Link to="/register" state={{ from }}>Đăng ký</Link>
      </p>
    </div>
  );
}

export function Register() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const from = (useLocation().state as { from?: string } | null)?.from;
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  // Once the account exists, signing in needs a token of its own, so the captcha asks again.
  const [created, setCreated] = useState<{ email: string; password: string } | null>(null);
  const captcha = useCaptcha(created ? 'login' : 'register');

  async function signIn(account: { email: string; password: string }, token: string | null) {
    try {
      await login(account.email, account.password, token);
      navigate(from ?? '/', { replace: true });
    } catch (err) {
      setError(err);
      captcha.reset();
      setBusy(false);
    }
  }

  useEffect(() => {
    if (created && captcha.needed && captcha.token) void signIn(created, captcha.token);
  }, [created, captcha.needed, captcha.token]);

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (created) return;
    const form = new FormData(e.currentTarget);
    const account = { email: String(form.get('email')), password: String(form.get('password')) };
    setBusy(true);
    setError(null);
    try {
      await api('/api/v1/auth/register', {
        method: 'POST',
        body: { ...account, fullName: String(form.get('fullName')), captchaToken: captcha.token ?? undefined },
        auth: false,
      });
    } catch (err) {
      setError(err);
      captcha.reset();
      setBusy(false);
      return;
    }
    if (captcha.needed) setCreated(account);
    else await signIn(account, null);
  }

  return (
    <div className="page narrow">
      <h1>Tạo tài khoản</h1>
      <form className="form" onSubmit={submit}>
        <label>
          Họ và tên
          <input name="fullName" autoComplete="name" required maxLength={100} />
        </label>
        <label>
          Email
          <input name="email" type="email" autoComplete="email" required maxLength={254} />
        </label>
        <label>
          Mật khẩu
          <input name="password" type="password" autoComplete="new-password" required minLength={8} maxLength={72} />
          <small>Ít nhất 8 ký tự.</small>
        </label>
        {created && <p className="notice">Đã tạo tài khoản. Xác minh thêm một lần để đăng nhập.</p>}
        <div ref={captcha.box} className="captcha" />
        <ErrorNote error={error ?? captcha.error} />
        <button className="button" disabled={busy || created !== null || !captcha.ready}>
          {busy ? (created ? 'Đang đăng nhập…' : 'Đang tạo tài khoản…') : 'Tạo tài khoản'}
        </button>
      </form>
      <p>
        Đã có tài khoản? <Link to="/login" state={{ from }}>Đăng nhập</Link>
      </p>
    </div>
  );
}
