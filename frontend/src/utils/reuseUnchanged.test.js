import { describe, expect, it } from 'vitest';
import reuseUnchanged from './reuseUnchanged';

const key = (i) => i.id;

describe('reuseUnchanged', () => {
  it('keeps the previous object when nothing changed and takes the new one when a field did', () => {
    const a = { id: 1, stock: 5 };
    const b = { id: 2, stock: 5 };
    const result = reuseUnchanged([a, b], [{ id: 1, stock: 5 }, { id: 2, stock: 4 }], key);
    expect(result[0]).toBe(a);
    expect(result[1]).not.toBe(b);
    expect(result[1].stock).toBe(4);
  });

  it('returns the new list on the first load and includes new items', () => {
    const next = [{ id: 1 }];
    expect(reuseUnchanged([], next, key)).toBe(next);
    expect(reuseUnchanged(null, next, key)).toBe(next);
    expect(reuseUnchanged([{ id: 9 }], [{ id: 1 }], key)).toEqual([{ id: 1 }]);
  });
});
