import { describe, expect, it } from 'vitest';
import { homePathFor, isPathHiddenForRole } from './roleHome';

describe('homePathFor', () => {
  it('el vendedor entra por el punto de venta', () => {
    expect(homePathFor('SELLER')).toBe('/pos');
  });
  it('el resto conserva su pantalla de siempre', () => {
    expect(homePathFor('ADMINISTRATOR')).toBe('/');
    expect(homePathFor('SUPERVISOR')).toBe('/');
    expect(homePathFor('SUPER_ADMIN')).toBe('/backoffice');
    expect(homePathFor(undefined)).toBe('/');
  });
});

describe('isPathHiddenForRole', () => {
  it('al vendedor se le ocultan el dashboard, la facturación y el catálogo e inventario', () => {
    for (const path of ['/', '/invoicing', '/products', '/services', '/inventory']) {
      expect(isPathHiddenForRole('SELLER', path)).toBe(true);
    }
  });
  it('al vendedor le quedan las pantallas de venta', () => {
    for (const path of ['/pos', '/sales', '/cash', '/customers', '/credit']) {
      expect(isPathHiddenForRole('SELLER', path)).toBe(false);
    }
  });
  it('los demás roles no pierden ninguna', () => {
    for (const role of ['ADMINISTRATOR', 'SUPERVISOR']) {
      for (const path of ['/', '/invoicing', '/products', '/services', '/inventory']) {
        expect(isPathHiddenForRole(role, path)).toBe(false);
      }
    }
  });
});
