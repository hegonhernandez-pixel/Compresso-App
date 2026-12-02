const $ = id => document.getElementById(id);
const sections = ['Inicio', 'Canales', 'Películas', 'Series', 'Favoritos', 'Ajustes'];
const builtIn = JSON.parse(CompressoNative.catalog());
let imported = stored('gabotv-playlists');
let favorites = stored('compresso-tv-favs');
let section = 'Inicio';
let selected;

function stored(key) {
    try {
        const parsed = JSON.parse(localStorage.getItem(key) || '[]');
        return Array.isArray(parsed) ? parsed : [];
    } catch { return []; }
}

for (const name of sections) {
    const button = document.createElement('button');
    button.textContent = name;
    button.onclick = () => {
        if (name === 'Ajustes') {
            $('settings').showModal();
            return;
        }
        section = name;
        $('search').value = '';
        render();
    };
    $('nav').append(button);
}

function render() {
    for (const button of $('nav').children) button.classList.toggle('active', button.textContent === section);
    $('eyebrow').textContent = section;
    $('title').textContent = section === 'Inicio' ? 'Catálogo' : section;
    const query = $('search').value.toLocaleLowerCase();
    const language = $('lang').value;
    const items = [...builtIn, ...imported].filter(item =>
        (section === 'Inicio' || section === item.kind || section === 'Favoritos' && favorites.includes(item.id)) &&
        item.name.toLocaleLowerCase().includes(query) && (!language || !item.lang || item.lang === language));
    $('grid').replaceChildren();
    for (const item of items) {
        const button = document.createElement('button');
        button.className = 'tile';
        if (item.poster?.startsWith('https://')) {
            const image = document.createElement('img');
            image.className = 'poster';
            image.loading = 'lazy';
            image.referrerPolicy = 'no-referrer';
            image.alt = '';
            image.src = item.poster;
            image.onerror = () => image.remove();
            button.append(image);
        }
        const title = document.createElement('span');
        title.textContent = item.name;
        button.append(title);
        button.onclick = () => open(item, button);
        $('grid').append(button);
    }
    if (!items.length) $('grid').textContent = 'No hay títulos para esta selección.';
}

function playable() {
    const episodes = selected.episodes || [];
    return episodes.length ? episodes[$('episodes').selectedIndex] : selected;
}

function updatePlay() {
    const item = playable();
    $('play').disabled = !item?.enabled || !item.url;
    $('status').textContent = $('play').disabled ? 'Fuente de reproducción no disponible.' : '';
}

function open(item, button) {
    selected = item;
    $('name').textContent = item.name;
    $('info').textContent = [item.kind, item.lang, item.source, item.license].filter(Boolean).join(' · ');
    $('description').textContent = item.description || '';
    const episodes = item.episodes || [];
    $('episodes').replaceChildren(...episodes.map(episode => new Option(episode.name)));
    $('episodes').hidden = !episodes.length;
    $('favorite').textContent = favorites.includes(item.id) ? '★ Quitar favorito' : '☆ Agregar favorito';
    updatePlay();
    $('detail').showModal();
    $('detail').onclose = () => button.isConnected ? button.focus() : $('nav').querySelector('.active')?.focus();
}

window.receiveList = (text, base, error) => {
    try {
        if (error) throw new Error(error);
        const added = parsePlaylist(text, base);
        if (!added.length) throw new Error('La lista no contiene enlaces HTTPS compatibles.');
        const merged = [...new Map([...imported, ...added].map(item => [item.id, item])).values()];
        localStorage.setItem('gabotv-playlists', JSON.stringify(merged));
        imported = merged;
        $('importStatus').textContent = 'Entradas leídas: ' + added.length;
        render();
    } catch (failure) {
        $('importStatus').textContent = failure instanceof SyntaxError ? 'JSON inválido.' : failure.message;
    }
};

$('loadUrl').onclick = () => {
    const url = $('listUrl').value.trim();
    if (!url.startsWith('https://')) {
        $('importStatus').textContent = 'Introduce una URL HTTPS.';
        return;
    }
    $('importStatus').textContent = 'Cargando lista…';
    CompressoNative.downloadList(url);
};
$('loadFile').onclick = () => CompressoNative.chooseList();
$('loadText').onclick = () => window.receiveList($('listText').value, '', '');
$('searchBtn').onclick = () => { $('search').hidden = false; $('search').focus(); };
$('search').oninput = render;
$('lang').onchange = render;
$('episodes').onchange = updatePlay;
$('favorite').onclick = () => {
    favorites = favorites.includes(selected.id) ? favorites.filter(id => id !== selected.id) : [...favorites, selected.id];
    localStorage.setItem('compresso-tv-favs', JSON.stringify(favorites));
    $('favorite').textContent = favorites.includes(selected.id) ? '★ Quitar favorito' : '☆ Agregar favorito';
    render();
};
$('play').onclick = () => {
    const item = playable();
    if (item?.enabled && item.url) CompressoNative.play(item.url);
};
$('close').onclick = () => $('detail').close();
$('closeSettings').onclick = () => $('settings').close();
document.addEventListener('keydown', event => {
    if (!['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key) ||
        ['INPUT', 'SELECT', 'TEXTAREA'].includes(event.target.tagName)) return;
    const scope = document.querySelector('dialog[open]') || document;
    const controls = [...scope.querySelectorAll('button,input,select,textarea')]
        .filter(control => control.getClientRects().length && !control.disabled);
    if (!controls.length) return;
    const index = controls.indexOf(document.activeElement);
    const columns = getComputedStyle($('grid')).gridTemplateColumns.split(' ').length;
    let step = ['ArrowRight', 'ArrowDown'].includes(event.key) ? 1 : -1;
    if (event.key.endsWith('Down') || event.key.endsWith('Up')) {
        const gridIndex = [...$('grid').children].indexOf(document.activeElement);
        if (gridIndex >= 0) step *= Math.min(columns, event.key === 'ArrowUp' ? gridIndex + 1 : columns);
    }
    controls[Math.max(0, Math.min(controls.length - 1, index + step))].focus();
    event.preventDefault();
});
$('clock').textContent = new Date().toLocaleTimeString('es', {hour: '2-digit', minute: '2-digit'});
render();
document.querySelector('nav button').focus();
