import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import ProductPromotionsPanel from './ProductPromotionsPanel';

vi.mock('../../hooks/useModal', () => ({ default: () => ({ confirm: vi.fn(), notify: vi.fn() }) }));
vi.mock('../../services/promotionsApi', () => ({
  createProductPromotionApi: vi.fn(),
  deleteProductPromotionApi: vi.fn(),
  getProductPromotionsApi: vi.fn(async () => []),
  updateProductPromotionApi: vi.fn(),
}));
vi.mock('../../services/productsApi', () => ({
  getProductPresentationsApi: vi.fn(async () => []),
  getProductsApi: vi.fn(async () => []),
}));

afterEach(cleanup);

const field = (label) => screen.getByLabelText(label);
const type = (label, value) => fireEvent.change(field(label), { target: { value } });

describe('ProductPromotionsPanel dates', () => {
  it('keeps the last day and the duration in step, whichever is edited', () => {
    render(<ProductPromotionsPanel />);
    type('Desde', '2026-12-28');

    type('Días que dura', '3');
    expect(field('Hasta').value).toBe('2026-12-30');

    type('Hasta', '2027-01-02');
    expect(field('Días que dura').value).toBe('6');

    type('Desde', '2027-01-01');
    expect(field('Hasta').value).toBe('2027-01-06');
  });

  it('keeps a last day before the first one on screen and leaves the duration empty', () => {
    render(<ProductPromotionsPanel />);
    type('Desde', '2026-12-28');
    type('Hasta', '2026-12-20');

    expect(field('Hasta').value).toBe('2026-12-20');
    expect(field('Días que dura').value).toBe('');
  });
});
