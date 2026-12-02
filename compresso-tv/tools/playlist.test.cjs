const test = require('node:test');
const assert = require('node:assert/strict');
const {parsePlaylist} = require('../android/app/src/main/assets/playlist.js');

test('M3U preserves titles, resolves relative media and logos, and deduplicates', () => {
    const rows = parsePlaylist('#EXTM3U\n#EXTINF:-1 tvg-logo="logo.png" group-title="Películas",A, B\nfilm.mp4\n#EXTINF:-1,A, B\nfilm.mp4', 'https://example.com/list.m3u');
    assert.equal(rows.length, 1);
    assert.equal(rows[0].name, 'A, B');
    assert.equal(rows[0].url, 'https://example.com/film.mp4');
    const [item] = parsePlaylist('#EXTINF:-1 tvg-logo="logo.png" group-title="Películas",Film\nfilm.mp4', 'https://example.com/list.m3u');
    assert.equal(item.poster, 'https://example.com/logo.png');
    assert.equal(item.kind, 'Películas');
});

test('filters unsafe protocols and empty URLs', () => {
    assert.deepEqual(parsePlaylist('{"items":[{},{"url":"file:///etc/passwd"},{"url":"https://a:b@example.com"}]}', 'https://example.com/list.json'), []);
    const [item] = parsePlaylist('Canal | https://example.com/channel.m3u8');
    assert.equal(item.kind, 'Canales');
    assert.equal(item.name, 'Canal');
    assert.equal(item.poster, '');
});

test('remote HLS manifest is one playable item and is not parsed as a channel list', () => {
    const [item] = parsePlaylist('#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nsegment.ts', 'https://example.com/live.m3u8');
    assert.equal(item.url, 'https://example.com/live.m3u8');
});

test('JSON arrays and format-specific groups preserve categories', () => {
    const [movie, show] = parsePlaylist('{"movies":[{"title":"P","directUrl":"https://example.com/p.mp4"}],"series":[{"title":"S","url":"https://example.com/s.m3u8"}]}');
    assert.equal(movie.kind, 'Películas');
    assert.equal(show.kind, 'Series');
    assert.throws(() => parsePlaylist('{oops'), SyntaxError);
});
