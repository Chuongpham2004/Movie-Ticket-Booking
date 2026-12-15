import { describe, expect, it } from 'vitest';
import { youtubeId } from './trailer';

describe('youtubeId', () => {
  it('reads both kinds of YouTube link', () => {
    expect(youtubeId('https://www.youtube.com/watch?v=aqz-KE-bpKQ')).toBe('aqz-KE-bpKQ');
    expect(youtubeId('https://youtu.be/aqz-KE-bpKQ')).toBe('aqz-KE-bpKQ');
  });

  it('refuses anything else', () => {
    expect(youtubeId(null)).toBeNull();
    expect(youtubeId('https://vimeo.com/1084537')).toBeNull();
    expect(youtubeId('https://www.youtube.com/watch?v=aqz-KE-bpKQ&x="><script>')).toBeNull();
  });
});
