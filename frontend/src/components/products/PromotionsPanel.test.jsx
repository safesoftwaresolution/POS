import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import PromotionsPanel from './PromotionsPanel';
import {
  createPromotionApi, deletePromotionApi, getPromotionsApi, setPromotionsEnabledApi, updatePromotionApi,
} from '../../services/promotionsApi';

vi.mock('./ProductPromotionsPanel', () => ({ default: () => null }));

const modal = vi.hoisted(() => ({ confirm: vi.fn(), notify: vi.fn() }));

vi.mock('../../hooks/useModal', () => ({ default: () => modal }));
vi.mock('../../services/promotionsApi', () => ({
  createPromotionApi: vi.fn(),
  deletePromotionApi: vi.fn(),
  getPromotionsApi: vi.fn(),
  setPromotionsEnabledApi: vi.fn(),
  updatePromotionApi: vi.fn(),
}));

const saved = { id: 7, name: 'Cliente frecuente', amount: 2500.5 };

beforeEach(() => {
  vi.clearAllMocks();
  getPromotionsApi.mockResolvedValue({ enabled: false, promotions: [saved] });
  modal.confirm.mockResolvedValue(true);
});

afterEach(cleanup);

describe('PromotionsPanel', () => {
  it('lets the administrator turn store promotions on', async () => {
    render(<PromotionsPanel />);
    const toggle = await screen.findByRole('switch', { name: 'Promociones en el punto de venta' });
    await waitFor(() => expect(toggle.disabled).toBe(false));

    fireEvent.click(toggle);

    await waitFor(() => expect(setPromotionsEnabledApi).toHaveBeenCalledWith(true));
    expect(toggle.getAttribute('aria-checked')).toBe('true');
  });

  it('creates a fixed-amount promotion from the Products panel', async () => {
    render(<PromotionsPanel />);
    await screen.findByText('Cliente frecuente');
    fireEvent.change(screen.getByPlaceholderText('Ej: Cliente frecuente'), { target: { value: 'Vecino' } });
    fireEvent.change(screen.getByLabelText('Valor a descontar'), { target: { value: '1250,25' } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear' }));

    await waitFor(() => expect(createPromotionApi).toHaveBeenCalledWith({ name: 'Vecino', amount: 1250.25 }));
  });

  it('keeps cents when editing and can delete an existing promotion', async () => {
    render(<PromotionsPanel />);
    await screen.findByText('Cliente frecuente');
    fireEvent.click(screen.getByRole('button', { name: 'Editar Cliente frecuente' }));
    expect(screen.getByLabelText('Valor a descontar').value).toBe('2.500,5');
    fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
    await waitFor(() => expect(updatePromotionApi).toHaveBeenCalledWith(7, { name: 'Cliente frecuente', amount: 2500.5 }));

    fireEvent.click(screen.getByRole('button', { name: 'Eliminar Cliente frecuente' }));
    await waitFor(() => expect(deletePromotionApi).toHaveBeenCalledWith(7));
  });
});
