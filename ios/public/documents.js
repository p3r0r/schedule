import { docxRows, pdfRows } from './schedule.js';

const vendor = new URL('./vendor/', import.meta.url);
const word = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main';
const children = (element, name) => [...element.children].filter(child => child.namespaceURI === word && child.localName === name);

export async function readDocx(bytes) {
  const { unzipSync, strFromU8 } = await import('./vendor/fflate.mjs');
  const { 'word/document.xml': xml } = unzipSync(bytes, {
    filter: file => file.name === 'word/document.xml' && file.originalSize <= 12 * 1024 * 1024,
  });
  if (!xml || xml.length > 12 * 1024 * 1024) throw new Error('Invalid DOCX document');
  const source = strFromU8(xml);
  if (/<!DOCTYPE/i.test(source)) throw new Error('Invalid DOCX XML');
  const doc = new DOMParser().parseFromString(source, 'application/xml');
  const output = [];
  for (const table of doc.getElementsByTagNameNS(word, 'tbl')) {
    const rows = children(table, 'tr').map(row => children(row, 'tc').map(cell =>
      children(cell, 'p').map(paragraph => [...paragraph.getElementsByTagNameNS(word, 't')]
        .map(text => text.textContent).join('')).join('\n')));
    const header = rows.findIndex(row => row.length === 5 && /группа/i.test(row[0]) && /пар/i.test(row[1]));
    if (header >= 0) output.push(...docxRows(rows.slice(header + 1).filter(row => row.length === 5)));
  }
  return output;
}

function tableEdges(operators, rectangle, constructPath) {
  const horizontal = new Map();
  for (const [index, operator] of operators.fnArray.entries()) {
    if (operator !== constructPath) continue;
    const [operations, points] = operators.argsArray[index];
    if (operations.length !== 1 || operations[0] !== rectangle) continue;
    const [x, y, width, height] = points;
    if (height <= 0 || height > 2 || width < 18 || width > 400) continue;
    if (!horizontal.has(y)) horizontal.set(y, []);
    horizontal.get(y).push([x, x + width]);
  }
  return [...horizontal].flatMap(([y, cells]) => {
    cells.sort((a, b) => a[0] - b[0]);
    if (cells.length !== 5 || !cells.slice(1).every(([x], index) => Math.abs(x - cells[index][1]) < 3)) return [];
    return [{ y, edges: [...cells.map(([x]) => x - 1), cells[4][1] + 1] }];
  });
}

function joinItems(items) {
  let end = -Infinity;
  let text = '';
  for (const item of items.sort((a, b) => a.transform[4] - b.transform[4])) {
    const x = item.transform[4];
    if (x - end > 1 && text) text += ' ';
    text += item.str;
    end = x + item.width;
  }
  return text.replace(/\s+/g, ' ').trim();
}

export async function readPdf(bytes) {
  const { getDocument, GlobalWorkerOptions, OPS } = await import('./vendor/pdf.mjs');
  GlobalWorkerOptions.workerSrc = new URL('pdf.worker.mjs', vendor).href;
  const loading = getDocument({
    data: bytes, isEvalSupported: false, useSystemFonts: false, disableFontFace: true,
    cMapUrl: new URL('cmaps/', vendor).href, cMapPacked: true,
    standardFontDataUrl: new URL('standard_fonts/', vendor).href,
  });
  const rows = [];
  try {
    const pdf = await loading.promise;
    if (pdf.numPages > 40) throw new Error('Too many pages');
    let availableEdges = [];
    for (let index = 1; index <= pdf.numPages; index++) {
      const page = await pdf.getPage(index);
      const { items } = await page.getTextContent();
      const lines = [];
      for (const item of items.filter(item => item.str?.trim()).sort((a, b) => b.transform[5] - a.transform[5])) {
        const y = item.transform[5];
        if (!lines.length || lines.at(-1).y - y > 2) lines.push({ y, items: [] });
        lines.at(-1).items.push(item);
      }
      if (!lines.length) continue;
      const pageEdges = tableEdges(await page.getOperatorList(), OPS.rectangle, OPS.constructPath);
      if (pageEdges.length) availableEdges = pageEdges;
      for (const { y, items } of lines) {
        const bounds = availableEdges.reduce((nearest, table) =>
          Math.abs(y - table.y) < Math.abs(y - nearest.y) ? table : nearest, { y: Infinity });
        if (!bounds.edges) continue;
        const columns = [[], [], [], [], []];
        for (const item of items) {
          const x = item.transform[4];
          const column = bounds.edges.findIndex(edge => x < edge) - 1;
          if (column >= 0) columns[column].push(item);
        }
        const row = columns.map(joinItems);
        if (/группа/i.test(row[0]) || /(?:^\d\s*курс|группы коррекции|расписание|утверждаю|директор)/i.test(row.join(' ').trim())) continue;
        if (!rows.length && !/^[1-4](?:\.|\s|$)/.test(row[1]) && !/разговоры о важном/i.test(row[1] + row[2])) continue;
        if (/разговоры о важном/i.test(row[1]) && !row[2]) [row[1], row[2]] = ['', row[1]];
        rows.push(row);
      }
      page.cleanup();
    }
    return pdfRows(rows);
  } finally {
    await loading.destroy();
  }
}
