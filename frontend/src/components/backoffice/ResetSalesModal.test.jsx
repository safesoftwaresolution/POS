import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import ResetSalesModal from './ResetSalesModal';
import { resetBackofficeStoreSalesApi } from '../../services/backoffice/storesApi';

vi.mock('../../services/backoffice/storesApi', () => ({ resetBackofficeStoreSalesApi: vi.fn() }));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

const store = { id: 5, name: 'Centro' };
const confirmButton = () => screen.getByRole('button', { name: /^reiniciar ventas$/i });
const typeName = (value) => fireEvent.change(screen.getByLabelText(/nombre del local/i), { target: { value } });

describe('ResetSalesModal', () => {
  it('only resets after the store name is typed', async () => {
    vi.mocked(resetBackofficeStoreSalesApi).mockResolvedValue(null);
    const onDone = vi.fn();
    render(<ResetSalesModal store={store} onClose={() => {}} onDone={onDone} />);

    typeName('Norte');
    expect(confirmButton().disabled).toBe(true);
    typeName('centro');
    fireEvent.click(confirmButton());

    await waitFor(() => expect(onDone).toHaveBeenCalled());
    expect(resetBackofficeStoreSalesApi).toHaveBeenCalledWith(5, 'centro');
  });

  it('shows why the reset was refused and stays open', async () => {
    vi.mocked(resetBackofficeStoreSalesApi).mockRejectedValue(new Error('Hay documentos en producción'));
    const onDone = vi.fn();
    render(<ResetSalesModal store={store} onClose={() => {}} onDone={onDone} />);

    typeName('Centro');
    fireEvent.click(confirmButton());

    expect(await screen.findByText(/documentos en producción/i)).toBeTruthy();
    expect(onDone).not.toHaveBeenCalled();
  });
});
