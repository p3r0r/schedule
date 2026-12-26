export const disk = 'https://disk.yandex.ru/d/dixfX_wF6wcCmg';
export const college = 'https://dtk-dz.ru/raspisanie-zanyatij-2/';
const api = 'https://cloud-api.yandex.net/v1/disk/public/resources';
const schoolClock = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Moscow', dateStyle: 'short' });
const months = 'января февраля марта апреля мая июня июля августа сентября октября ноября декабря'.split(' ');

export function moscowDay(offset = 0, now = new Date()) {
  const date = new Date(`${schoolClock.format(now)}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + offset);
  return date.toISOString().slice(0, 10);
}

export function dateFromName(name) {
  const match = name.match(/(?:^|[^\d])(\d{1,2})[.\-_\s]+(\d{1,2})[.\-_\s]+(20\d{2}|\d{2})(?!\d)/)
    ?? name.match(/(?:^|[^\d])(\d{1,2})[.\-_\s]+(\d{2})(20\d{2}|\d{2})(?!\d)/)
    ?? name.match(/(?:^|[^\d])(\d{1,2})\s+([а-яё]+)\s+(20\d{2}|\d{2})(?!\d)/iu);
  if (!match) return null;
  const [, day, month, year] = match;
  const monthNumber = Number(month) || months.indexOf(month.toLowerCase()) + 1;
  const key = `${year.length === 2 ? `20${year}` : year}-${String(monthNumber).padStart(2, '0')}-${day.padStart(2, '0')}`;
  const date = new Date(`${key}T00:00:00Z`);
  return Number.isNaN(+date) || date.toISOString().slice(0, 10) !== key ? null : key;
}

export function mergeCatalog(files) {
  const days = new Map();
  for (const file of files) {
    if (!days.has(file.date)) days.set(file.date, { date: file.date, files: [] });
    days.get(file.date).files.push(file);
  }
  const priority = file => file.url ? 0 : file.kind === 'pdf' ? 1 : 2;
  for (const day of days.values()) day.files.sort((a, b) => priority(a) - priority(b));
  return [...days.values()].sort((a, b) => b.date.localeCompare(a.date));
}

async function request(url, cache = 'default') {
  const response = await fetch(url, { cache, signal: AbortSignal.timeout(15000), credentials: 'omit', referrerPolicy: 'no-referrer' });
  if (!response.ok) throw new Error(`HTTP ${response.status}`);
  return response;
}

async function diskJSON(path, parameters = {}, action = '') {
  const query = new URLSearchParams({ public_key: disk, ...parameters });
  if (path) query.set('path', path);
  return (await request(`${api}${action}?${query}`)).json();
}

async function diskFiles() {
  const queue = [{ path: '', depth: 0 }];
  const visited = new Set();
  const files = [];
  while (queue.length && visited.size < 40) {
    const batch = queue.splice(0, Math.min(4, 40 - visited.size));
    await Promise.all(batch.map(async ({ path, depth }) => {
      visited.add(path);
      for (let offset = 0; offset < 1000; offset += 100) {
        const { _embedded } = await diskJSON(path, { limit: 100, offset });
        const items = _embedded?.items;
        if (!Array.isArray(items)) throw new Error('Invalid public disk folder');
        for (const item of items) {
          if (typeof item.path !== 'string' || typeof item.name !== 'string') continue;
          if (item.type === 'dir' && depth < 3 && !visited.has(item.path)) {
            queue.push({ path: item.path, depth: depth + 1 });
          }
          const date = dateFromName(item.name);
          const kind = item.name.match(/\.(pdf|docx)$/i)?.[1].toLowerCase();
          if (item.type === 'file' && date && kind) {
            files.push({ date, kind, path: item.path, name: item.name, revision: item.modified ?? '' });
          }
        }
        if (items.length < 100) break;
      }
    }));
  }
  return files;
}

async function siteFiles() {
  const data = await (await request('https://dtk-dz.ru/wp-json/wp/v2/pages/4781?_fields=content')).json();
  const doc = new DOMParser().parseFromString(data.content.rendered, 'text/html');
  return [...doc.querySelectorAll('a[href]')].flatMap(anchor => {
    const url = new URL(anchor.getAttribute('href'), college);
    if (url.origin !== new URL(college).origin || !/\.pdf$/i.test(url.pathname)) return [];
    const name = decodeURIComponent(url.pathname.split('/').pop());
    const date = dateFromName(anchor.textContent) ?? dateFromName(name);
    return date ? [{ date, kind: 'pdf', url: url.href, name }] : [];
  });
}

export async function fetchCatalog() {
  const [diskResult, siteResult] = await Promise.allSettled([diskFiles(), siteFiles()]);
  const files = [diskResult, siteResult].flatMap(result => result.status === 'fulfilled' ? result.value : []);
  if (!files.length) throw new Error('No schedule documents available');
  return mergeCatalog(files);
}

export async function documentURL(file) {
  if (file.url) return file.url;
  const { href } = await diskJSON(file.path, {}, '/download');
  const url = new URL(href);
  if (url.protocol !== 'https:' || !['downloader.disk.yandex.ru', 'mds.storage.yandex.net'].includes(url.hostname)) {
    throw new Error('Unknown download host');
  }
  return url.href;
}

export async function fetchDocument(file) {
  const response = await request(await documentURL(file), 'no-store');
  const reader = response.body.getReader();
  const chunks = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > 16 * 1024 * 1024) {
      await reader.cancel();
      throw new Error('Document too large');
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.length;
  }
  return bytes;
}
