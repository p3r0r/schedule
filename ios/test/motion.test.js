import assert from 'node:assert/strict';
import test from 'node:test';
import { dockPosition, spring, shouldDismissSheet } from '../public/motion.js';

test('the Android spring overshoots and settles at exactly the resting scale', () => {
  assert.equal(spring(0), 0);
  assert.ok(spring(0.3) > 1);
  assert.equal(spring(1), 1);
});

test('the dock follows the finger between tabs and stays within the row', () => {
  assert.deepEqual(dockPosition(0, 100, 3), { index: 0, left: 0, width: 100, x: -6, y: 2 });
  assert.deepEqual(dockPosition(100, 100, 3), { index: 0, left: 39, width: 122, x: -3, y: 0.5 });
  assert.equal(dockPosition(101, 100, 3).index, 1);
  assert.deepEqual(dockPosition(400, 100, 3), { index: 2, left: 200, width: 100, x: 6, y: 2 });
});

test('the date sheet closes at the Android distance or velocity threshold', () => {
  assert.equal(shouldDismissSheet(120, 1100, 500), false);
  assert.equal(shouldDismissSheet(121, 0, 500), true);
  assert.equal(shouldDismissSheet(9, 1101, 500), true);
});
