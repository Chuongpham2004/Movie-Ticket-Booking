import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { api, endSession, hasSession, onSessionChange, startSession } from './api';
import type { Profile, Tokens } from './types';

interface Auth {
  user: Profile | null;
  /** True until a saved session has been checked. */
  loading: boolean;
  login(email: string, password: string, captchaToken?: string | null): Promise<Profile>;
  logout(): Promise<void>;
}

const AuthContext = createContext<Auth | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<Profile | null>(null);
  const [loading, setLoading] = useState(hasSession());

  useEffect(() => {
    if (hasSession()) {
      api<Profile>('/api/v1/users/me')
        .then(setUser)
        .catch(() => setUser(null))
        .finally(() => setLoading(false));
    }
    return onSessionChange(() => setUser(null));
  }, []);

  const login = useCallback(async (email: string, password: string, captchaToken?: string | null) => {
    const tokens = await api<Tokens>('/api/v1/auth/login', {
      method: 'POST',
      body: { email, password, captchaToken: captchaToken ?? undefined },
      auth: false,
    });
    startSession(tokens);
    const profile = await api<Profile>('/api/v1/users/me');
    setUser(profile);
    return profile;
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = localStorage.getItem('chieu-bong.refresh');
    await Promise.allSettled([
      api('/api/v1/users/me/monitoring-session', { method: 'DELETE' }),
      refreshToken && api('/api/v1/auth/logout', { method: 'POST', body: { refreshToken }, auth: false }),
    ]);
    endSession();
  }, []);

  return <AuthContext.Provider value={{ user, loading, login, logout }}>{children}</AuthContext.Provider>;
}

export function useAuth(): Auth {
  const auth = useContext(AuthContext);
  if (!auth) throw new Error('useAuth outside AuthProvider');
  return auth;
}
