/** Textos y casillas de la gráfica del Dashboard según el período: hoy se ve hora por hora, el resto día por día. */
export const periodLabel = (days) => (days === 1 ? 'hoy' : `últimos ${days} días`);

export const previousLabel = (days) => (days === 1 ? 'ayer' : `${days} días antes`);

/** `buckets` de ventas: `[{ value, count }]` en el orden de `keys`. En un solo día la llave es la hora (`HH`). */
export function bucketSales(sales, keys, byHour) {
  const buckets = new Map(keys.map((key) => [key, { value: 0, count: 0 }]));
  sales.forEach((s) => {
    const createdAt = s.createdAt || '';
    const bucket = buckets.get(byHour ? createdAt.slice(11, 13) : createdAt.slice(0, 10));
    if (bucket) {
      bucket.value += Number(s.totalAmount || 0);
      bucket.count += 1;
    }
  });
  return [...buckets.values()];
}

export const HOURS = Array.from({ length: 24 }, (_, hour) => String(hour).padStart(2, '0'));
