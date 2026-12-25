import { cp, mkdir, readdir, readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';

await mkdir('dist/vendor', { recursive: true });
await cp('public', 'dist', { recursive: true });
const pdf = 'node_modules/pdfjs-dist';
for (const name of ['pdf.mjs', 'pdf.worker.mjs']) {
  await cp(`${pdf}/legacy/build/${name}`, `dist/vendor/${name}`);
}
for (const name of ['cmaps', 'standard_fonts']) {
  await cp(`${pdf}/${name}`, `dist/vendor/${name}`, { recursive: true });
}
await cp(`${pdf}/LICENSE`, 'dist/vendor/LICENSE.pdfjs');
await cp('node_modules/fflate/esm/browser.js', 'dist/vendor/fflate.mjs');
await cp('node_modules/fflate/LICENSE', 'dist/vendor/LICENSE.fflate');

const shell = (await readdir('public')).filter(name => !['sw.js', '_headers'].includes(name)).sort();
const offline = ['./', ...shell.map(name => `./${name}`)];
const hash = createHash('sha256');
for (const name of ['sw.js', ...shell]) hash.update(await readFile(`public/${name}`));
hash.update(await readFile('package-lock.json'));
const serviceWorker = (await readFile('public/sw.js', 'utf8'))
  .replace('__VERSION__', hash.digest('hex').slice(0, 12))
  .replace('self.APP_SHELL', JSON.stringify(offline));
await writeFile('dist/sw.js', serviceWorker);
