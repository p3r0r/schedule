import { documentURL, fetchCatalog, fetchDocument, moscowDay } from './sources.js';
import { bells, findScheduleDocument, lessonTime, matchesTeacher, normalizeGroup } from './schedule.js';
import { enter, installDateSheet, installDock, installPressFeedback } from './motion.js';

const $ = id => document.getElementById(id);
function element(tag, text, className) {
  const node = document.createElement(tag);
  if (text) node.textContent = text;
  if (className) node.className = className;
  return node;
}

function button(text, className, action) {
  const node = element('button', text, className);
  node.type = 'button';
  node.addEventListener('click', action);
  return node;
}

function stored(key, fallback) {
  try { return JSON.parse(localStorage.getItem(`dtk:${key}`)) ?? fallback; }
  catch { return fallback; }
}

function save(key, value) {
  try { localStorage.setItem(`dtk:${key}`, JSON.stringify(value)); }
  catch { /* The current session still works if browser storage is unavailable. */ }
}

const profile = $('profile');
const dateSheet = installDateSheet($('dates'));
const preferences = stored('preferences', { mode: 'student', student: '', teacher: '', theme: 'dark', accent: 'green' });
if (preferences.theme === 'system') preferences.theme = 'dark';
let catalog = stored('catalog', []);
const cached = new Map(stored('documents-v1', []));
const pending = new Map();
const knownPeople = stored('people', { student: [], teacher: [] });
let teacherIndex = stored('teacher-index', { names: [], dates: [], aliases: {} });
const collator = new Intl.Collator('ru', { numeric: true });
const dateFormat = options => new Intl.DateTimeFormat('ru-RU', { ...options, timeZone: 'UTC' });
const longDate = dateFormat({ day: 'numeric', month: 'long' });
const shortDate = dateFormat({ day: '2-digit', month: '2-digit' });
const weekday = dateFormat({ weekday: 'long' });
const utcDate = day => new Date(`${day}T00:00:00Z`);
const tabs = [...document.querySelectorAll('[data-tab]')];
const selectDock = installDock(document.querySelector('.dock'), tabs, navigateTab);
installPressFeedback();
const isStudent = () => preferences.mode === 'student';
const person = () => preferences[preferences.mode];
let selection = '';
let screen = 'schedule';
let shownTab = -1;
let offline = false;
let refreshing = false;
let scheduleRun = 0;
let pickerRun = 0;

function orderedDays() {
  const today = moscowDay();
  const dates = new Set(catalog.map(day => day.date));
  if (!isStudent()) for (const date of teacherIndex.dates) dates.add(date);
  const sorted = [...dates].sort();
  return [...sorted.filter(date => date >= today), ...sorted.filter(date => date < today).reverse()].map(date => ({ date }));
}

async function teacherJSON(path) {
  const response = await fetch(path, { cache: 'no-cache', signal: AbortSignal.timeout(10000) });
  if (!response.ok) throw new Error(`Teacher data: ${response.status}`);
  return response.json();
}

const teacherKey = name => name.toLowerCase().replaceAll('ё', 'е').replace(/[\s.]/g, '');

function showScreen(tab, focus = false) {
  const index = Math.max(0, tabs.findIndex(button => button.dataset.tab === tab));
  const direction = shownTab < 0 ? 0 : Math.sign(index - shownTab);
  selectDock(index, shownTab < 0);
  shownTab = index;
  screen = tab === 'schedule' && !person() ? 'picker' : tab;
  for (const name of ['schedule', 'picker', 'bells', 'settings']) $(name + '-screen').hidden = name !== screen;
  for (const button of tabs) {
    if (button.dataset.tab === tab || screen === 'picker' && button.dataset.tab === 'schedule') button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  }
  window.scrollTo(0, 0);
  animateScreen(direction);
  if (screen === 'picker') void loadPeople();
  if (focus) {
    const heading = $(`${screen}-screen`).querySelector('h1');
    heading.tabIndex = -1;
    heading.focus({ preventScroll: true });
  }
}

function animateScreen(direction = 0) {
  const current = $(`${screen}-screen`);
  enter(current, { direction });
  if (screen === 'schedule') {
    const cards = current.querySelectorAll('.profile-card, .quick-actions, .date-strip');
    cards.forEach((card, i) => enter(card, { delay: i * 45 }));
    $('results').querySelectorAll('.lesson, .wide').forEach((card, i) => enter(card, { delay: Math.min(i, 8) * 45 }));
  } else if (screen === 'bells') {
    $('bells').querySelectorAll('.bell-card').forEach((card, i) => enter(card, { delay: i * 45 }));
  }
}

function updateSettings() {
  const student = isStudent();
  document.documentElement.dataset.theme = preferences.theme;
  document.documentElement.dataset.accent = preferences.accent;
  document.querySelector('meta[name=theme-color]').content = { light: '#ffffff', dark: '#06080d', amoled: '#000000' }[preferences.theme];
  $('mode-title').textContent = student ? "Students'" : "Teachers'";
  $('mode-hint').textContent = student ? 'Нажми, чтобы сменить на преподавателя' : 'Нажми, чтобы сменить на ученика';
  $('picker-eyebrow').textContent = student ? 'ДТК · Расписание' : 'ДТК · Преподаватели';
  $('picker-title').textContent = student ? 'Выбери группу' : 'Выбери преподавателя';
  $('picker-subtitle').textContent = student ? 'Все пары, звонки и уведомления о новом расписании.' : 'Пары, кабинеты и группы на каждый учебный день.';
  profile.setAttribute('aria-label', student ? 'Найти группу' : 'Найти преподавателя');
  profile.placeholder = student ? 'Начни вводить: КСК-4, 22.1…' : 'Начни вводить: Семенова, Варданян…';
  for (const node of document.querySelectorAll('[data-person]')) node.textContent = person() || 'Не выбрана';
  const [scheduleLabel, settingsLabel] = document.querySelectorAll('[data-person-label]');
  scheduleLabel.textContent = student ? 'Моя группа' : 'Мой преподаватель';
  settingsLabel.textContent = student ? 'Группа' : 'Преподаватель';
  for (const key of ['theme', 'accent']) {
    for (const node of document.querySelectorAll(`[data-${key}-choice]`)) node.setAttribute('aria-pressed', node.dataset[`${key}Choice`] === preferences[key]);
  }
  $('notify').checked = Boolean(preferences.notify);
}

function updateDates() {
  const day = utcDate(selection);
  $('schedule-date').textContent = longDate.format(day);
  $('weekday').textContent = weekday.format(day);
  const strip = $('date-strip');
  const previous = strip.scrollLeft;
  const chips = orderedDays().map(({ date }) => {
    const chip = button(shortDate.format(utcDate(date)), 'glass', () => selectDate(date, true));
    chip.setAttribute('aria-label', longDate.format(utcDate(date)));
    chip.setAttribute('aria-pressed', date === selection);
    return chip;
  });
  strip.replaceChildren(...chips);
  strip.scrollLeft = previous;
  const active = strip.querySelector('[aria-pressed=true]');
  if (active && !strip.closest('[hidden]')) {
    const container = strip.getBoundingClientRect();
    const bounds = active.getBoundingClientRect();
    if (bounds.left < container.left || bounds.right > container.right) strip.scrollLeft += bounds.left - container.left - 24;
  }
}

function rememberDocument(day, record) {
  cached.delete(day);
  cached.set(day, record);
  if (cached.size > 20) cached.delete(cached.keys().next().value);
  save('documents-v1', [...cached]);
}

function cachedDay(date, group) {
  const record = cached.get(date);
  if (!group) return record;
  return cached.get(`${date}:${group}`) ??
    (record?.lessons.some(lesson => lesson.subject && normalizeGroup(lesson.group) === group) ? record : undefined);
}

function loadDay(day, group = '', refreshDocument = false) {
  const key = group ? `${day.date}:${group}` : day.date;
  const signature = JSON.stringify([3, group, day.files]);
  const old = cachedDay(day.date, group);
  if (old && (offline || !refreshDocument && old.signature === signature && !old.fallback)) return Promise.resolve(old);
  const inFlight = pending.get(signature);
  if (inFlight) return refreshDocument ? inFlight.catch(() => {}).then(() => loadDay(day, group, true)) : inFlight;
  const request = (async () => {
    const { readDocx, readPdf } = await import('./documents.js');
    try {
      const document = await findScheduleDocument(day.files, group, async file => {
        const bytes = await fetchDocument(file);
        return file.kind === 'pdf' ? readPdf(bytes) : readDocx(bytes);
      });
      const record = { date: day.date, signature, ...document };
      rememberDocument(key, record);
      return record;
    } catch (error) {
      if (old) return { ...old, stale: true };
      throw error;
    }
  })().finally(() => pending.delete(signature));
  pending.set(signature, request);
  return request;
}

function lessonCard(lesson, date) {
  const time = lessonTime(date, lesson.slot);
  const row = element('li', '', 'lesson glass');
  if (!lesson.slot) {
    row.classList.add('talks');
    row.append(element('strong', lesson.subject), element('p', time));
    return row;
  }
  const badge = element('span', String(lesson.slot), 'slot');
  badge.setAttribute('aria-label', `${lesson.slot}-я пара`);
  const content = element('div');
  if (!lesson.subject) {
    row.classList.add('window');
    content.append(element('p', `Окно · ${time}`));
  } else {
    const description = [isStudent() && lesson.teacher, lesson.room && `каб. ${lesson.room}`, lesson.groups && `гр. ${lesson.groups}`].filter(Boolean).join(' · ');
    if (time) content.append(element('small', time));
    content.append(element('strong', lesson.subject));
    if (description) content.append(element('p', description));
  }
  row.append(badge, content);
  return row;
}

function renderDay(record) {
  const lessons = (isStudent()
    ? record.lessons.filter(lesson => normalizeGroup(lesson.group) === normalizeGroup(person()))
    : [...record.lessons]).sort((a, b) => a.slot - b.slot);
  const list = element('ol', '', 'lessons');
  for (const lesson of lessons) list.append(lessonCard(lesson, record.date));
  const count = lessons.filter(item => item.slot && item.subject).length;
  const plural = new Intl.PluralRules('ru').select(count);
  const total = count ? `${count} ${{ one: 'пара', few: 'пары', many: 'пар' }[plural]}` : 'В этот день пар нет.';
  const original = button('Открыть оригинал', 'wide glass', async () => {
    original.disabled = true;
    try { location.assign(await documentURL(record.file)); }
    catch { $('status').textContent = 'Не удалось открыть оригинал. Проверьте подключение к интернету.'; }
    finally { original.disabled = false; }
  });
  $('results').replaceChildren(list, element('p', total, 'lesson-count'));
  if (record.file?.url || record.file?.path) $('results').append(original);
}

async function showDay(refreshDocument = false) {
  const run = ++scheduleRun;
  if (!person()) return;
  updateDates();
  const status = $('status');
  if (!isStudent()) {
    const date = selection;
    const name = person();
    $('results').replaceChildren();
    status.textContent = 'Загружаю пары…';
    try {
      const day = await teacherJSON(`./teacher-days/${date}.json`);
      if (run !== scheduleRun) return;
      const record = Object.entries(day).find(([key]) => teacherKey(key) === teacherKey(name))?.[1];
      renderDay({ date, lessons: [], ...record });
      status.textContent = '';
      if (screen === 'schedule') animateScreen();
    } catch {
      if (run === scheduleRun) status.textContent = 'Нет доступного расписания преподавателя на эту дату.';
    }
    return;
  }
  const day = catalog.find(entry => entry.date === selection);
  const group = normalizeGroup(person());
  const old = cachedDay(selection, group);
  $('results').replaceChildren();
  if (old) renderDay(old);
  status.textContent = old ? '' : day ? 'Загружаю пары…' : 'На выбранную дату расписание ещё не опубликовано.';
  if (screen === 'schedule') animateScreen();
  if (!day) return;
  try {
    const record = await loadDay(day, group, refreshDocument);
    if (run !== scheduleRun) return;
    if (record !== old) {
      renderDay(record);
      if (screen === 'schedule') animateScreen();
    }
    status.textContent = offline || record.stale ? 'Показано сохранённое расписание.' : '';
  } catch {
    if (run === scheduleRun) status.textContent = offline ? 'Расписание на эту дату не сохранено.' : 'Не удалось загрузить расписание.';
  }
}

function selectDate(day, focusChip = false) {
  selection = day;
  void showDay();
  if (focusChip) $('date-strip').querySelector('[aria-pressed=true]')?.focus({ preventScroll: true });
}

function renderPeople(loading = false) {
  const query = profile.value.trim();
  const values = isStudent() ? knownPeople.student : teacherIndex.names;
  const visible = values.filter(value => !query || (isStudent()
    ? normalizeGroup(value).includes(normalizeGroup(query))
    : matchesTeacher(value, query)));
  $('picker-status').textContent = visible.length ? `Найдено: ${visible.length}`
    : loading ? 'Загружаю список…' : values.length ? 'Ничего не нашлось. Проверь запрос.' : 'Список пуст. Проверь подключение к интернету.';
  $('suggestions').replaceChildren(...visible.map(value => button(value, 'glass', () => selectPerson(value))));
}

async function loadPeople() {
  const run = ++pickerRun;
  if (!isStudent()) {
    renderPeople(refreshing);
    return;
  }
  renderPeople(refreshing || !offline && navigator.onLine && catalog.length > 0);
  const candidates = orderedDays().slice(0, 3);
  if (offline || !navigator.onLine || !candidates.length) return;
  const records = await Promise.allSettled(candidates.map(day => loadDay(day)));
  const values = new Set(knownPeople.student);
  for (const record of records) {
    if (record.status !== 'fulfilled') continue;
    for (const lesson of record.value.lessons) {
      if (lesson.group) values.add(lesson.group);
    }
  }
  knownPeople.student = [...values].sort(collator.compare);
  save('people', knownPeople);
  if (run === pickerRun && isStudent() && screen === 'picker') renderPeople();
}

function selectPerson(value) {
  preferences[preferences.mode] = value;
  save('preferences', preferences);
  updateSettings();
  selection ||= orderedDays()[0]?.date ?? moscowDay();
  showScreen('schedule', true);
  void showDay();
}

async function refresh() {
  if (refreshing) return;
  refreshing = true;
  $('refresh').disabled = true;
  if (screen === 'picker') renderPeople(true);
  const previousDates = new Set(catalog.map(day => day.date));
  const hadDates = orderedDays().length > 0;
  const indexRequest = teacherJSON('./teachers.json').then(index => {
    if (!index.names?.length || !Array.isArray(index.dates)) throw new Error('Empty teacher index');
    teacherIndex = index;
    save('teacher-index', index);
    const previous = preferences.teacher;
    const alias = Object.entries(index.aliases ?? {}).find(([key]) => teacherKey(key) === teacherKey(previous))?.[1];
    const matches = previous ? index.names.filter(name => matchesTeacher(name, previous)) : [];
    const name = alias ?? index.names.find(name => teacherKey(name) === teacherKey(previous))
      ?? (matches.length === 1 ? matches[0] : previous);
    if (name !== previous) {
      preferences.teacher = name;
      save('preferences', preferences);
      updateSettings();
    }
  }).catch(() => {});
  try {
    if (!navigator.onLine) throw new Error('Offline');
    catalog = await fetchCatalog();
    save('catalog', catalog);
    offline = false;
    const today = moscowDay();
    const added = catalog.some(day => day.date >= today && !previousDates.has(day.date));
    if (added && previousDates.size && preferences.notify && globalThis.Notification?.permission === 'granted') {
      void notify('Опубликовано новое расписание.').catch(() => {});
    }
  } catch {
    offline = true;
  } finally {
    await indexRequest;
    refreshing = false;
    $('refresh').disabled = false;
  }
  if (!hadDates || !selection) selection = orderedDays()[0]?.date ?? moscowDay();
  if (screen === 'picker') void loadPeople();
  if (person()) void showDay(!offline);
}

async function enableNotifications() {
  if (!globalThis.Notification || !navigator.serviceWorker || await Notification.requestPermission() !== 'granted') {
    throw new Error('Notifications unavailable');
  }
}

async function notify(message) {
  const registration = await navigator.serviceWorker.getRegistration();
  if (!registration?.active) throw new Error('No active service worker');
  await registration.showNotification('Расписание ДТК', { body: message, icon: './icon-192.png' });
}

function navigateTab(tab) {
  if (tabs[shownTab] !== tab || screen === 'picker' && person()) showScreen(tab.dataset.tab);
}

for (const tab of tabs) tab.addEventListener('click', () => navigateTab(tab));
$('gear').addEventListener('click', () => showScreen('settings', true));
$('switch-mode').addEventListener('click', () => {
  preferences.mode = isStudent() ? 'teacher' : 'student';
  save('preferences', preferences);
  selection = orderedDays()[0]?.date ?? moscowDay();
  profile.value = '';
  updateSettings();
  shownTab = -1;
  showScreen('schedule', Boolean(person()));
  void showDay();
});
for (const change of document.querySelectorAll('[data-picker]')) change.addEventListener('click', () => {
  profile.value = '';
  showScreen('picker', true);
});
profile.addEventListener('input', () => renderPeople(refreshing));
$('profile-form').addEventListener('submit', event => {
  event.preventDefault();
  const query = profile.value.trim();
  if (!query) return;
  if (isStudent()) selectPerson(query);
  else {
    const matches = teacherIndex.names.filter(name => matchesTeacher(name, query));
    const name = matches.find(name => teacherKey(name) === teacherKey(query)) ?? (matches.length === 1 ? matches[0] : '');
    if (name) selectPerson(name);
  }
});
for (const shortcut of document.querySelectorAll('[data-day]')) shortcut.addEventListener('click', () => selectDate(moscowDay(Number(shortcut.dataset.day))));
$('open-dates').addEventListener('click', () => {
  const today = moscowDay();
  $('date-list').replaceChildren(...orderedDays().map(({ date }) => {
    const past = date < today;
    const row = button(longDate.format(utcDate(date)) + (past ? ' · прошло' : ''), past ? 'past' : '', () => {
      void dateSheet.close();
      selectDate(date);
    });
    row.setAttribute('aria-pressed', date === selection);
    return row;
  }));
  dateSheet.open();
});
$('refresh').addEventListener('click', () => refresh());
$('check-updates').addEventListener('click', async event => {
  const control = event.currentTarget;
  const status = $('settings-status');
  control.disabled = true;
  status.textContent = 'Проверяю обновления…';
  try {
    const registration = await navigator.serviceWorker?.getRegistration();
    if (!registration?.active) throw new Error('No active service worker');
    await registration.update();
    status.textContent = registration.waiting || registration.installing
      ? 'Найдена новая версия. Закройте приложение и откройте его снова.'
      : 'Установлена последняя версия.';
  } catch {
    status.textContent = 'Не удалось проверить обновления.';
  } finally {
    control.disabled = false;
  }
});
for (const key of ['theme', 'accent']) {
  for (const choice of document.querySelectorAll(`[data-${key}-choice]`)) choice.addEventListener('click', () => {
    preferences[key] = choice.dataset[`${key}Choice`];
    save('preferences', preferences);
    updateSettings();
    animateScreen();
  });
}

$('notify').addEventListener('change', async event => {
  preferences.notify = event.target.checked;
  event.target.disabled = true;
  try {
    if (preferences.notify) await enableNotifications();
    $('settings-status').textContent = preferences.notify ? 'Уведомления приходят при проверке с открытым приложением.' : '';
  } catch {
    preferences.notify = false;
    $('settings-status').textContent = 'Уведомления недоступны. На iPhone откройте приложение с экрана «Домой» и разрешите уведомления.';
  } finally {
    event.target.disabled = false;
    save('preferences', preferences);
    updateSettings();
  }
});
$('test-notification').addEventListener('click', async () => {
  try {
    await enableNotifications();
    await notify('Тестовое уведомление');
    $('settings-status').textContent = 'Тестовое уведомление отправлено.';
  } catch {
    $('settings-status').textContent = 'Не удалось показать уведомление. Проверьте разрешения приложения.';
  }
});

for (const [index, [title, times]] of Object.entries(bells).entries()) {
  const section = element('section', '', 'bell-card glass');
  const heading = element('header');
  heading.append(element('h2', title), element('small', ['с разговорами', 'учебные дни', 'короткий день'][index]));
  section.append(heading);
  const rows = times.map((time, pair) => [`${pair + 1} пара`, time]);
  if (!index) rows.unshift(['Разговоры о важном', lessonTime('', 0)]);
  const list = element('dl');
  for (const [label, time] of rows) {
    const row = element('div');
    row.append(element('dt', label), element('dd', time));
    list.append(row);
  }
  section.append(list);
  $('bells').append(section);
}

selection = orderedDays()[0]?.date ?? moscowDay();
updateSettings();
showScreen('schedule');
if (person()) void showDay();
void refresh();
if ('serviceWorker' in navigator) void navigator.serviceWorker.register('./sw.js').catch(() => {});
