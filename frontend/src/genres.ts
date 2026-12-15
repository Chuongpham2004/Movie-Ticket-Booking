import { api } from './api';
import type { Genre } from './types';
import { useLoad } from './useLoad';

/** Turns genre codes into their Vietnamese names; codes show until the list arrives. */
export function useGenreNames(): (codes: string[]) => string {
  const genres = useLoad(() => api<Genre[]>('/api/v1/genres', { auth: false }), []);
  return (codes) => codes.map((c) => genres.data?.find((g) => g.code === c)?.name ?? c).join(', ');
}
