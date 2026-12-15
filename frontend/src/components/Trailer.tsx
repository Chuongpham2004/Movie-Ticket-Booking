import { useRef, useState } from 'react';
import { youtubeId } from '../trailer';
import type { Movie } from '../types';

/**
 * A button that plays the film's trailer in a dialog. The player exists only while the dialog
 * is open, so closing it stops the sound.
 */
export function TrailerButton({ movie, className = 'button button-light' }: { movie: Pick<Movie, 'title' | 'trailerUrl'>; className?: string }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [open, setOpen] = useState(false);
  const id = youtubeId(movie.trailerUrl);
  if (!id) return null;

  return (
    <>
      <button
        type="button"
        className={className}
        onClick={() => {
          setOpen(true);
          dialog.current?.showModal();
        }}
      >
        Trailer
      </button>
      <dialog
        ref={dialog}
        className="trailer"
        aria-label={`Trailer ${movie.title}`}
        onClose={() => setOpen(false)}
        onClick={(e) => e.target === e.currentTarget && dialog.current?.close()}
      >
        <div className="trailer-head">
          <p>{movie.title}</p>
          <button type="button" className="trailer-close" onClick={() => dialog.current?.close()} aria-label="Đóng trailer">
            ×
          </button>
        </div>
        <div className="trailer-frame">
          {open && (
            // YouTube refuses to play without knowing which site embeds it, so this frame sends the origin.
            <iframe
              src={`https://www.youtube-nocookie.com/embed/${id}?autoplay=1&rel=0`}
              title={`Trailer ${movie.title}`}
              allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
              referrerPolicy="strict-origin-when-cross-origin"
              allowFullScreen
            />
          )}
        </div>
      </dialog>
    </>
  );
}
