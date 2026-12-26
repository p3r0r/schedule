const clean = value => value.replace(/\s+/g, ' ').trim();
const groupPattern = /^(?:[А-ЯЁA-Z]{1,8}[\s-]*\d{1,4}|\d{2,4})(?:[./-]\d{1,2})?$/iu;
const teacherPattern = /[А-ЯЁ][а-яё]+(?:-[А-ЯЁ]?[а-яё]+)*\s+[А-ЯЁ]\s*\.?\s*[А-ЯЁ]\s*\.?/gu;

export function normalizeGroup(value) {
  return value.toUpperCase().replace(/[ABCEHKMOPTXY]/g, letter => 'АВСЕНКМОРТХУ'['ABCEHKMOPTXY'.indexOf(letter)])
    .replace(/[\s_./-]/g, '');
}

export async function findScheduleDocument(files, group, read) {
  let first;
  let incomplete = false;
  for (const [index, file] of files.entries()) {
    try {
      const lessons = await read(file);
      if (lessons.some(lesson => lesson.subject)) {
        const record = { file, lessons, fallback: index > 0 };
        if (!group || lessons.some(lesson => lesson.subject && normalizeGroup(lesson.group) === group)) return record;
        first ??= record;
        continue;
      }
    } catch {
      // Try the remaining documents before reporting a load failure.
    }
    incomplete = true;
  }
  if (first && !incomplete) return first;
  throw new Error('No matching schedule could be verified');
}

const normalizeName = value => value.toLocaleLowerCase('ru').replace(/ё/g, 'е').replace(/[^а-я-]/g, '');

export function matchesTeacher(name, query) {
  return normalizeName(name).startsWith(normalizeName(query));
}

function slots(value, subject) {
  if (/разговоры о важном/i.test(subject) && !/^[1-4]/.test(value)) return [0];
  const match = value.match(/^([1-4])\.?(?:\s*[-–—]\s*([1-4])\.?)?(?:\s*\([^)]*\))?$/);
  if (!match) return [];
  const first = Number(match[1]);
  const last = Math.max(first, Number(match[2] ?? first));
  return Array.from({ length: last - first + 1 }, (_, index) => first + index);
}

function entries(group, slot, subject, name, room) {
  if (!clean(subject) && !clean(name) && !clean(room)) return [{ group, slot, subject: '', teacher: '', room: '' }];
  const names = [...name.matchAll(teacherPattern)].map(match => clean(match[0]));
  const rooms = room.split(/\n|[;,/]/).map(clean).filter(Boolean);
  if (names.length === 2 && /^\d{6}$/.test(room)) rooms.splice(0, 1, room.slice(0, 3), room.slice(3));
  return (names.length ? names : [clean(name)]).map((teacher, index) => ({
    group, slot, subject: clean(subject) || 'Занятие', teacher,
    room: rooms.length === names.length ? rooms[index] : clean(room),
  }));
}

export function docxRows(rows) {
  let group = '';
  return rows.flatMap(([label, pair, subject, teacher, room]) => {
    if (groupPattern.test(clean(label))) group = clean(label);
    return group ? slots(clean(pair), subject).flatMap(slot => entries(group, slot, subject, teacher, room)) : [];
  });
}

export function pdfRows(rows) {
  const result = [];
  let group = '';
  let block = [];
  let current;
  function flush() {
    if (group) {
      for (const { slot, lines } of block) {
        let subject = '';
        for (const [title, teacher, room] of lines) {
          if (title) subject = clean(`${subject} ${title}`);
          if (teacher || room) result.push(...entries(group, slot, subject, teacher, room));
        }
        if (!lines.some(([, teacher, room]) => teacher || room)) result.push(...entries(group, slot, subject, '', ''));
      }
    }
    group = '';
    block = [];
    current = undefined;
  }
  for (const [label, pair, title, teacher, room] of rows) {
    const pairSlots = slots(pair, title);
    const isGroup = groupPattern.test(label);
    if (group && ((isGroup && label !== group) || (pairSlots.length && current && pairSlots[0] <= current.slot))) flush();
    if (isGroup) group = label;
    for (const slot of pairSlots) {
      current = { slot, lines: [[title, teacher, room]] };
      block.push(current);
    }
    if (!pairSlots.length && current && (title || teacher || room)) current.lines.push([title, teacher, room]);
  }
  flush();
  return result;
}

export const bells = {
  'Понедельник': ['09:10 – 10:40', '11:00 – 12:30', '12:50 – 14:20', '14:30 – 16:00'],
  'Вторник – пятница': ['08:30 – 10:00', '10:20 – 11:50', '12:10 – 13:40', '13:50 – 15:20'],
  'Суббота': ['08:30 – 09:50', '10:00 – 11:20', '11:30 – 12:50', '13:00 – 14:20'],
};

export function lessonTime(date, slot) {
  const weekday = new Date(`${date}T00:00:00Z`).getUTCDay();
  if (slot === 0) return '08:30 – 09:00';
  return bells[weekday === 1 ? 'Понедельник' : weekday === 6 ? 'Суббота' : 'Вторник – пятница'][slot - 1];
}
