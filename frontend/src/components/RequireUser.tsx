import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useAuth } from '../auth';

export function RequireUser({ admin = false, children }: { admin?: boolean; children: ReactNode }) {
  const { user, loading } = useAuth();
  const location = useLocation();
  if (loading) return <p className="quiet page">Đang tải…</p>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  if (admin && user.role !== 'ADMIN') {
    return (
      <section className="page">
        <h1>Chỉ dành cho quản trị viên</h1>
        <p>Tài khoản {user.email} không có quyền quản trị.</p>
      </section>
    );
  }
  return children;
}
