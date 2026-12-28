const sameFields = (a, b) => {
  const keys = Object.keys(a);
  return keys.length === Object.keys(b).length && keys.every((k) => Object.is(a[k], b[k]));
};

/**
 * After a refresh, keeps the previous object of every item whose fields did not change, so memoized children
 * (catalog cards) skip rendering. `previous` may be empty or not an array on the first load.
 */
export default function reuseUnchanged(previous, next, keyOf) {
  if (!Array.isArray(previous) || previous.length === 0) return next;
  const before = new Map(previous.map((item) => [keyOf(item), item]));
  return next.map((item) => {
    const old = before.get(keyOf(item));
    return old && sameFields(old, item) ? old : item;
  });
}
