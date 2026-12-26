import assert from 'node:assert/strict';
import test from 'node:test';
import { dateFromName, mergeCatalog, moscowDay } from '../public/sources.js';
import { docxRows, pdfRows, matchesTeacher, lessonTime, findScheduleDocument } from '../public/schedule.js';

test('catalog accepts single-digit and Russian month dates', () => {
  assert.equal(dateFromName('7.9.2026.pdf'), '2026-09-07');
  assert.equal(dateFromName('7 сентября 2026.pdf'), '2026-09-07');
  assert.equal(dateFromName('31 сентября 2026.pdf'), null);
});

test('group schedule tries the backup when the first document covers another group', async () => {
  const files = ['first.pdf', 'backup.docx'];
  const read = async file => [{ group: file === files[0] ? '10' : '11', subject: 'Математика' }];
  const record = await findScheduleDocument(files, '11', read);
  assert.equal(record.file, 'backup.docx');
  assert.equal(record.lessons[0].group, '11');
  assert.equal((await findScheduleDocument(files, '12', read)).file, 'first.pdf');
});

test('an unreadable backup cannot confirm that a group has no classes', async () => {
  await assert.rejects(findScheduleDocument(['first.pdf', 'backup.docx'], '11', async file => {
    if (file === 'backup.docx') throw new Error('offline');
    return [{ group: '10', subject: 'Математика' }];
  }));
});

test('catalog accepts the actual filename variants and rejects invalid dates', () => {
  assert.equal(dateFromName('Расписание 03.112026.pdf'), '2026-11-03');
  assert.equal(dateFromName('Расписание 05.11..2026.pdf'), '2026-11-05');
  assert.equal(dateFromName('Расписание 31.02.2026.docx'), null);
  assert.equal(moscowDay(1, new Date('2026-12-24T21:30Z')), '2026-12-26');
  assert.deepEqual(mergeCatalog([{ date: '2026-11-03', kind: 'docx' }, { date: '2026-11-03', kind: 'pdf' }])[0].files.map(file => file.kind), ['pdf', 'docx']);
});

test('DOCX carries merged group cells and expands pair ranges', () => {
  assert.deepEqual(docxRows([
    ['Группа', '№ пары', 'Дисциплина', 'Преподаватель', 'Кабинет'],
    ['22.1', '1.–2.', 'Физика', 'Иванова И.И.', '202'],
    ['', '3.', 'Математика', 'Петров П.П.', '104'],
  ]).map(({ group, slot, subject }) => [group, slot, subject]), [
    ['22.1', 1, 'Физика'], ['22.1', 2, 'Физика'], ['22.1', 3, 'Математика'],
  ]);
});

test('DOCX keeps windows and recognises the one-digit groups from Android', () => {
  assert.deepEqual(docxRows([
    ['КСК-4', '1.', 'Сессия', '', ''],
    ['', '2.–3.', '', '', ''],
    ['ОП-1', '1.', 'Информатика', 'Иванова И.И.', '317'],
  ]).map(({ group, slot, subject }) => [group, slot, subject]), [
    ['КСК-4', 1, 'Сессия'], ['КСК-4', 2, ''], ['КСК-4', 3, ''], ['ОП-1', 1, 'Информатика'],
  ]);
});

test('PDF assigns the group centered alongside the second pair to the whole block', () => {
  assert.deepEqual(pdfRows([
    ['', '1.', 'Физика', 'Иванова И.И.', '202'],
    ['10', '2.', 'Математика', 'Петров П.П.', '104'],
    ['', '', '', 'Сидоров С.С.', '105'],
    ['', '1.', 'Химия', 'Белов Б.Б.', '106'],
    ['11', '2.', 'История', 'Степанова С.С.', '302'],
  ]).map(({ group, slot, room }) => [group, slot, room]), [
    ['10', 1, '202'], ['10', 2, '104'], ['10', 2, '105'], ['11', 1, '106'], ['11', 2, '302'],
  ]);
});

test('teacher search supports initials and ё, bells follow the Moscow school day', () => {
  assert.ok(matchesTeacher('Семёнова Е.Н.', 'семенова ен'));
  assert.ok(!matchesTeacher('Семёнова Е.Н.', 'семенова еа'));
  assert.equal(lessonTime('2026-12-07', 1), '09:10 – 10:40');
  assert.equal(lessonTime('2026-12-05', 4), '13:00 – 14:20');
});
