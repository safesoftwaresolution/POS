import { getCurrentCashSessionApi } from '../services/cashRegisterApi';
import useLoad from './useLoad';

/** La caja abierta del usuario (`null` si no tiene) con sus números en vivo. Se refresca sola mientras la pantalla está abierta. */
export default function useCashSession() {
  const { data, loading, error, reload } = useLoad(getCurrentCashSessionApi, [], {
    initial: null,
    autoRefresh: true,
    errorMessage: 'No se pudo consultar tu caja.',
  });
  return { session: data, loading, error, reload };
}
