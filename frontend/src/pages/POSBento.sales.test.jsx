import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import POSBento from './POSBento';
import { getPosCatalogApi, setProductPinApi } from '../services/productsApi';
import { getCustomerApi, getCustomersApi } from '../services/customersApi';
import { createSaleApi } from '../services/salesApi';
import { getParameterValuesApi } from '../services/parametersApi';
import { getCashAccessApi, getCurrentCashSessionApi, openCashSessionApi } from '../services/cashRegisterApi';

const notify = vi.fn();
const confirm = vi.fn();

vi.mock('../services/productsApi', () => ({ getPosCatalogApi: vi.fn(), setProductPinApi: vi.fn() }));
vi.mock('../services/servicesApi', () => ({ getServicesApi: vi.fn(async () => []) }));
vi.mock('../services/customersApi', () => ({ getCustomersApi: vi.fn(), getCustomerApi: vi.fn() }));
vi.mock('../services/categoriesApi', () => ({ getCategoriesApi: vi.fn(async () => []) }));
vi.mock('../services/parametersApi', () => ({ getParameterValuesApi: vi.fn(async () => []) }));
vi.mock('../services/billingApi', () => ({ getBillingSummaryApi: vi.fn(async () => null), getSaleInvoiceApi: vi.fn() }));
vi.mock('../services/settingsApi', () => ({ getBrandingApi: vi.fn(async () => null), getPosSettingsApi: vi.fn(async () => ({ showProductImages: false })) }));
vi.mock('../services/cashRegisterApi', () => ({
  getCurrentCashSessionApi: vi.fn(), getCashAccessApi: vi.fn(), openCashSessionApi: vi.fn(),
}));
vi.mock('../services/salesApi', () => ({ createSaleApi: vi.fn() }));
vi.mock('../hooks/useModal', () => ({ default: () => ({ notify, confirm }) }));
vi.mock('../hooks/useAuth', () => ({ default: () => ({ user: { storeId: 1, username: 'caja' } }) }));
vi.mock('../hooks/useStockStream', () => ({ default: () => {} }));
vi.mock('../components/pos/CashSessionBar', () => ({ default: () => null }));
vi.mock('../components/pos/VoiceAssistantBar', () => ({ default: () => null }));
vi.mock('../hooks/useVoiceAgent', () => ({ default: () => ({ reset: vi.fn() }) }));

const product = (id, name) => ({ id, name, internalCode: `P-${id}`, salePrice: 1000, quantityAvailable: 10, minStock: 0 });
const GENERAL = { id: 1, fullName: 'Cliente General', identification: '9999999999' };
const ANA = { id: 2, fullName: 'Ana', identification: '111' };

beforeEach(() => {
  vi.mocked(getPosCatalogApi).mockResolvedValue([product(1, 'Arroz Diana'), product(2, 'Aceite')]);
  vi.mocked(getCustomersApi).mockResolvedValue([ANA, GENERAL]);
  vi.mocked(getCurrentCashSessionApi).mockResolvedValue({ id: 7 });
  vi.mocked(getCashAccessApi).mockResolvedValue({ required: false });
});

afterEach(() => {
  sessionStorage.clear();
  localStorage.clear();
  cleanup();
  vi.clearAllMocks();
});

const open = async () => {
  const view = render(<POSBento />);
  await screen.findByRole('button', { name: 'Agregar Aceite' });
  return view;
};

const search = (text) => {
  const box = screen.getByPlaceholderText(/Buscar productos/);
  fireEvent.change(box, { target: { value: text } });
  fireEvent.keyDown(box, { key: 'Enter' });
  return box;
};

const quantity = (name) => screen.getByLabelText(`Cantidad de ${name}`);

const payExact = () => {
  fireEvent.click(screen.getByRole('button', { name: /COBRAR/ }));
  fireEvent.click(screen.getByRole('button', { name: 'Exacto' }));
  fireEvent.click(screen.getByRole('button', { name: /Confirmar cobro/ }));
};

describe('POS sale', () => {
  it('moves a pinned product to the front, and puts it back when the server refuses', async () => {
    let refuse;
    vi.mocked(setProductPinApi).mockReturnValue(new Promise((_, reject) => { refuse = reject; }));
    await open();
    const cards = () => screen.getAllByRole('button', { name: /^Agregar / }).map((b) => b.getAttribute('aria-label'));
    fireEvent.click(screen.getByRole('button', { name: 'Fijar Aceite al principio' }));
    expect(cards()).toEqual(['Agregar Aceite', 'Agregar Arroz Diana']);
    expect(setProductPinApi).toHaveBeenCalledWith(2, true);
    await act(async () => refuse(new Error('Sin conexión')));
    expect(cards()).toEqual(['Agregar Arroz Diana', 'Agregar Aceite']);
    expect(screen.getByText('Sin conexión')).toBeTruthy();
  });

  it('records the cash part of a split with a non-cash method first as received exactly', async () => {
    vi.mocked(getParameterValuesApi).mockResolvedValue([
      { code: 'CASH', label: 'Efectivo', active: true }, { code: 'NEQUI', label: 'Nequi', active: true },
    ]);
    vi.mocked(createSaleApi).mockResolvedValue({ id: 9, invoiceNumber: 'V-9' });
    await open();
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    fireEvent.click(screen.getByRole('button', { name: /COBRAR/ }));
    fireEvent.click(await screen.findByRole('button', { name: 'Nequi' }));
    fireEvent.click(screen.getByText('Pagar con varios medios'));
    fireEvent.change(screen.getByLabelText('Valor del medio 2'), { target: { value: '700' } });

    expect(screen.queryByLabelText('Efectivo recibido')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: /Confirmar cobro/ }));

    await waitFor(() => expect(createSaleApi).toHaveBeenCalled());
    expect(vi.mocked(createSaleApi).mock.calls[0][0].cashReceived).toBe(700);
  });

  it('preselects the general customer even when another one is listed first', async () => {
    await open();
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Cliente' }).value).toBe('1'));
  });

  it('adds the only product matching a name on Enter, and keeps the search when several match', async () => {
    await open();
    expect(search('arroz').value).toBe('');
    expect(quantity('Arroz Diana').value).toBe('1');
    expect(search('a').value).toBe('a');
  });

  it('applies a typed quantity and keeps the ticket after a reload', async () => {
    const view = await open();
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    fireEvent.change(quantity('Aceite'), { target: { value: '4' } });
    fireEvent.blur(quantity('Aceite'));
    view.unmount();

    await open();
    expect(quantity('Aceite').value).toBe('4');
  });

  it('sends the total on screen and tells the cashier when the sale was already recorded', async () => {
    vi.mocked(createSaleApi).mockRejectedValue(
      Object.assign(new Error('Ya quedó registrado como FACT-9'), { data: { error: 'SaleAlreadyRegistered' } }),
    );
    await open();
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    payExact();

    await waitFor(() => expect(notify).toHaveBeenCalledWith('Ya quedó registrado como FACT-9'));
    expect(vi.mocked(createSaleApi).mock.calls[0][0].totalAmount).toBe(1000);
    expect(screen.queryByRole('button', { name: /Confirmar cobro/ })).toBeNull();
    expect(quantity('Aceite').value).toBe('1');
  });
});

describe('POS held tickets', () => {
  const park = () => {
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
  };

  it('saves in one click a numbered ticket that outlives the tab and brings it back', async () => {
    const view = await open();
    park();
    expect(screen.queryByLabelText('Cantidad de Aceite')).toBeNull();
    view.unmount();
    sessionStorage.clear();

    await open();
    fireEvent.click(screen.getByRole('button', { name: /^Venta 1/ }));
    expect(quantity('Aceite').value).toBe('1');
    expect(screen.queryByRole('button', { name: /^Venta 1/ })).toBeNull();
  });

  it('never repeats a number, and a resumed ticket keeps its own', async () => {
    await open();
    park();
    park();
    fireEvent.click(screen.getByRole('button', { name: /^Venta 1/ }));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
    expect(screen.getAllByRole('button', { name: /^Venta / })).toHaveLength(2);
    expect(screen.getByRole('button', { name: /^Venta 1/ })).toBeTruthy();
    expect(screen.getByRole('button', { name: /^Venta 2/ })).toBeTruthy();

    confirm.mockResolvedValueOnce(true);
    fireEvent.click(screen.getByRole('button', { name: 'Descartar Venta 2' }));
    await waitFor(() => expect(screen.queryByRole('button', { name: /^Venta 2/ })).toBeNull());
    park();
    expect(screen.getByRole('button', { name: /^Venta 3/ })).toBeTruthy();
  });

  it('keeps only the id of the customer and reads the customer again when resumed', async () => {
    const view = await open();
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Cliente' }).value).toBe('1'));
    fireEvent.change(screen.getByRole('combobox', { name: 'Cliente' }), { target: { value: '2' } });
    park();
    expect(localStorage.getItem('pos:1:caja:held')).not.toContain('111');
    view.unmount();
    vi.mocked(getCustomersApi).mockResolvedValue([GENERAL]);
    vi.mocked(getCustomerApi).mockResolvedValue(ANA);

    await open();
    fireEvent.click(screen.getByRole('button', { name: /^Venta 1/ }));
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Cliente' }).value).toBe('2'));
    expect(getCustomerApi).toHaveBeenCalledWith(2);
  });

  it('keeps the retry key of a failed charge with its own ticket', async () => {
    vi.mocked(createSaleApi).mockRejectedValue(new Error('Sin conexión'));
    await open();
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    payExact();
    await waitFor(() => expect(notify).toHaveBeenCalledTimes(1));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));

    const chargeAgain = async (calls) => {
      fireEvent.click(screen.getByRole('button', { name: /Confirmar cobro/ }));
      await waitFor(() => expect(createSaleApi).toHaveBeenCalledTimes(calls));
      await waitFor(() => expect(notify).toHaveBeenCalledTimes(calls));
    };
    fireEvent.click(screen.getByRole('button', { name: 'Cerrar' }));
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Arroz Diana' }));
    fireEvent.click(screen.getByRole('button', { name: /COBRAR/ }));
    fireEvent.click(screen.getByRole('button', { name: 'Exacto' }));
    await chargeAgain(2);
    fireEvent.click(screen.getByRole('button', { name: 'Cerrar' }));
    fireEvent.click(screen.getByRole('button', { name: /^Venta 1/ }));
    fireEvent.click(screen.getByRole('button', { name: /COBRAR/ }));
    fireEvent.click(screen.getByRole('button', { name: 'Exacto' }));
    await chargeAgain(3);

    const keys = vi.mocked(createSaleApi).mock.calls.map((call) => call[1]);
    expect(keys[1]).not.toBe(keys[0]);
    expect(keys[2]).toBe(keys[0]);
  });

  it('discards a ticket only after confirming', async () => {
    await open();
    park();
    confirm.mockResolvedValueOnce(false);
    fireEvent.click(screen.getByRole('button', { name: 'Descartar Venta 1' }));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(1));
    expect(screen.getByRole('button', { name: /^Venta 1/ })).toBeTruthy();

    confirm.mockResolvedValueOnce(true);
    fireEvent.click(screen.getByRole('button', { name: 'Descartar Venta 1' }));
    await waitFor(() => expect(screen.queryByRole('button', { name: /^Venta 1/ })).toBeNull());
  });
});

describe('POS sale without an open cash session', () => {
  const charge = async () => {
    vi.mocked(getCurrentCashSessionApi).mockResolvedValue(null);
    vi.mocked(createSaleApi).mockResolvedValue({ id: 5 });
    await open();
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Aceite' }));
    payExact();
    await screen.findByRole('button', { name: 'Abrir caja' });
    expect(createSaleApi).not.toHaveBeenCalled();
  };

  it('opens the drawer and then records the sale', async () => {
    vi.mocked(openCashSessionApi).mockImplementation(async () => {
      vi.mocked(getCurrentCashSessionApi).mockResolvedValue({ id: 8 });
      return { id: 8 };
    });
    await charge();
    fireEvent.click(screen.getByRole('button', { name: 'Abrir caja' }));

    await waitFor(() => expect(createSaleApi).toHaveBeenCalledTimes(1));
    expect(openCashSessionApi).toHaveBeenCalledWith(0);
  });

  it('allows selling without a drawer when the store does not require one', async () => {
    await charge();
    fireEvent.click(screen.getByRole('button', { name: 'Vender sin caja' }));

    await waitFor(() => expect(createSaleApi).toHaveBeenCalledTimes(1));
    expect(openCashSessionApi).not.toHaveBeenCalled();
  });

  it('does not offer to sell without a drawer when the store requires one', async () => {
    vi.mocked(getCashAccessApi).mockResolvedValue({ required: true });
    await charge();

    expect(screen.queryByRole('button', { name: 'Vender sin caja' })).toBeNull();
  });
});
