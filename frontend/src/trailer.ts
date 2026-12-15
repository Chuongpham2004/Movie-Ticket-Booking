/** The video id in a YouTube link the movie service accepted, or null. */
export function youtubeId(url: string | null | undefined): string | null {
  const match = url?.match(/^https:\/\/(?:www\.youtube\.com\/watch\?v=|youtu\.be\/)([A-Za-z0-9_-]{11})$/);
  return match ? match[1] : null;
}
