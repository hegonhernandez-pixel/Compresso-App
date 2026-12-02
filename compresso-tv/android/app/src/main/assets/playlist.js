function parsePlaylist(text, base = '') {
    const items = [];
    function https(value) {
        if (typeof value !== 'string' || !value.trim()) return '';
        try {
            const url = base ? new URL(value, base) : new URL(value);
            return url.protocol === 'https:' && !url.username && !url.password ? url.href : '';
        } catch { return ''; }
    }
    function add(row) {
        if (!row || typeof row !== 'object') return;
        const url = https(row.url || row.directUrl || '');
        if (!url) return;
        const label = String(row.kind || row.type || row.group || '').toLowerCase();
        const kind = /serie|episode/.test(label) ? 'Series' : /movie|pel[ií]cula|film/.test(label) ? 'Películas' : 'Canales';
        items.push({id: 'import:' + url, url, enabled: true, kind,
            name: String(row.name || row.title || new URL(url).hostname),
            poster: https(row.poster || row.logo || ''), lang: String(row.lang || '')});
    }
    const input = text.trim();
    if (/^[{\[]/.test(input)) {
        const data = JSON.parse(input);
        if (Array.isArray(data)) data.forEach(add);
        else {
            for (const [key, kind] of Object.entries({items: '', channels: 'Canales', movies: 'Películas', series: 'Series'})) {
                if (Array.isArray(data[key])) data[key].forEach(row => add({...row, kind: row?.kind || kind}));
            }
        }
    } else {
        if (/^#EXT-X-/m.test(input)) {
            if (base) add({url: base});
            return items;
        }
        let row = {};
        for (const line of input.split(/\r?\n/).map(value => value.trim())) {
            if (line.startsWith('#EXTINF:')) {
                const comma = line.search(/,(?=(?:[^"]*"[^"]*")*[^"]*$)/);
                const attrs = comma < 0 ? line : line.slice(0, comma);
                row = {name: comma < 0 ? '' : line.slice(comma + 1).trim(),
                    logo: attrs.match(/\btvg-logo="([^"]*)"/i)?.[1],
                    group: attrs.match(/\bgroup-title="([^"]*)"/i)?.[1]};
            } else if (line && !line.startsWith('#')) {
                const pipe = line.indexOf('|');
                add({...row, url: pipe < 0 ? line : line.slice(pipe + 1).trim(),
                    name: pipe < 0 ? row.name : line.slice(0, pipe).trim()});
                row = {};
            }
        }
    }
    return [...new Map(items.map(item => [item.id, item])).values()];
}

if (typeof module !== 'undefined') module.exports = {parsePlaylist};
