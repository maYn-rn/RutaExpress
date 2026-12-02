import { dateInputToIso, formatDuration } from './format';

describe('formatDuration', () => {
  test.each([
    [null, null],
    [undefined, null],
    [6.6667, '7 s'],
    [59, '59 s'],
    [60, '1 min'],
    [2700, '45 min'],
    [3600, '1 h'],
    [8130, '2 h 15 min'],
  ])('%p -> %p', (seconds, expected) => {
    expect(formatDuration(seconds)).toBe(expected);
  });
});

test('dateInputToIso usa el inicio o el fin del dia local', () => {
  const from = new Date(dateInputToIso('2026-12-02'));
  const to = new Date(dateInputToIso('2026-12-02', true));

  expect([from.getHours(), from.getMinutes()]).toEqual([0, 0]);
  expect([to.getHours(), to.getMinutes(), to.getSeconds()]).toEqual([23, 59, 59]);
  expect(dateInputToIso('')).toBeUndefined();
});
