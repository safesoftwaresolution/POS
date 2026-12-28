import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import DeleteCatalogModal from './DeleteCatalogModal';
import { resetCatalogApi } from '../../services/productsApi';

vi.mock('../../services/productsApi', () => ({ resetCatalogApi: vi.fn().mockResolvedValue(undefined) }));
vi.mock('../../hooks/useStoreTemplate', () => ({ default: () => ({ storeName: 'Mi Tienda' }) }));

describe('DeleteCatalogModal', () => {
  afterEach(cleanup);

  it('only deletes after the store name is typed', async () => {
    const onDone = vi.fn();
    render(<DeleteCatalogModal onClose={() => {}} onDone={onDone} />);
    const button = screen.getByRole('button', { name: 'Eliminar todo' });

    fireEvent.change(screen.getByLabelText('Nombre del local'), { target: { value: 'otra' } });
    expect(button.disabled).toBe(true);

    fireEvent.change(screen.getByLabelText('Nombre del local'), { target: { value: ' mi tienda ' } });
    fireEvent.click(button);

    await waitFor(() => expect(onDone).toHaveBeenCalled());
    expect(resetCatalogApi).toHaveBeenCalledWith('mi tienda');
  });
});
