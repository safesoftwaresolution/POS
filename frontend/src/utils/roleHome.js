import { ROLES } from '../constants/roles';

/** Pantalla con la que arranca cada rol: el vendedor solo cobra, así que entra directo al punto de venta. */
export function homePathFor(role) {
  if (role === ROLES.SELLER) return '/pos';
  if (role === ROLES.SUPER_ADMIN) return '/backoffice';
  return '/';
}

/** Rutas que el vendedor no ve en el menú ni puede abrir escribiendo la URL (reflejan el trabajo de caja). */
const HIDDEN_FOR_SELLER = new Set(['/', '/invoicing', '/products', '/services', '/inventory']);

export function isPathHiddenForRole(role, path) {
  return role === ROLES.SELLER && HIDDEN_FOR_SELLER.has(path);
}
