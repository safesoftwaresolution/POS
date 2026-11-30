import { useEffect, useRef, useState } from 'react';
import { getProductApi } from '../../../services/productsApi';

/** Productos sugeridos que no están en la lista cargada, por id. Si una consulta falla, la línea queda sin producto. */
export default function useMissingProducts(rows, products) {
  const [found, setFound] = useState({});
  const requested = useRef(new Set());

  useEffect(() => {
    const ids = rows.flatMap((row) => [row.productId, ...row.candidates.map((c) => c.productId)]);
    ids.filter((id) => id && !requested.current.has(id) && !products.some((p) => p.id === id)).forEach((id) => {
      requested.current.add(id);
      getProductApi(id)
        .then((product) => setFound((current) => ({ ...current, [id]: product })))
        .catch(() => requested.current.delete(id));
    });
  }, [rows, products]);

  return found;
}
