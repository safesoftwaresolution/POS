import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import PlansBento from './PlansBento';
import { getPlansApi, updatePlanApi } from '../../services/backoffice/storesApi';

vi.mock('../../services/backoffice/storesApi', () => ({ getPlansApi: vi.fn(), updatePlanApi: vi.fn() }));

const plans = [
  {
    code: 'BASIC', name: 'Emprendedor', maxAdditionalUsers: 1, maxActiveUsers: 2, monthlyPrice: null, yearlyPrice: 500000,
    includedDocumentsPerYear: null, billingIncluded: false, extraPacks: [],
  },
  {
    code: 'STANDARD', name: 'Negocio', maxAdditionalUsers: 4, maxActiveUsers: 5, monthlyPrice: 59900, yearlyPrice: null,
    includedDocumentsPerYear: 300, billingIncluded: true,
    extraPacks: [{ documents: 60, price: 26000 }, { documents: 140, price: 60000 }],
  },
  {
    code: 'PRO', name: 'Profesional', maxAdditionalUsers: 10, maxActiveUsers: 11, monthlyPrice: 89900, yearlyPrice: null,
    includedDocumentsPerYear: null, billingIncluded: true, extraPacks: [],
  },
];

beforeEach(() => {
  vi.clearAllMocks();
  getPlansApi.mockResolvedValue(plans);
  updatePlanApi.mockResolvedValue(plans[0]);
});
afterEach(cleanup);

// Opens the editor of the plan in the given table row (0 = BASIC, 1 = STANDARD, 2 = PRO).
const openEditor = async (index = 0) => {
  render(<PlansBento />);
  const buttons = await screen.findAllByText('Editar');
  fireEvent.click(buttons[index]);
  await screen.findByText('Guardar');
};

const rowOf = (name) => screen.getByText(name).closest('tr');
const type = (label, value) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

it('lists name, code, users, prices, documents, billing and packs per plan', async () => {
  render(<PlansBento />);
  await screen.findByText('Negocio');
  const starter = rowOf('Emprendedor');
  expect(starter.textContent).toContain('BASIC');
  expect(starter.textContent).toContain('Precio por definir');
  expect(starter.textContent).toContain('$500.000');
  expect(starter.textContent).toContain('Sin facturación');
  expect(starter.textContent).toContain('No incluye');
  expect(starter.textContent).toContain('Sin paquetes');
  const business = rowOf('Negocio');
  expect(business.textContent).toContain('STANDARD');
  expect(business.textContent).toContain('$59.900');
  expect(business.textContent).toContain('300 documentos al año');
  expect(business.textContent).toContain('Incluida');
  expect(business.textContent).toContain('60 docs × $26.000');
  expect(business.textContent).toContain('140 docs × $60.000');
  expect(rowOf('Profesional').textContent).toContain('Sin definir');
});

it('does not offer the old price-only editor', async () => {
  render(<PlansBento />);
  await screen.findByText('Negocio');
  expect(screen.queryAllByText('Editar precios')).toHaveLength(0);
});

it('opens the editor with every field filled from the plan', async () => {
  await openEditor(1);
  expect(screen.getByLabelText('Nombre').value).toBe('Negocio');
  expect(screen.getByLabelText('Usuarios adicionales').value).toBe('4');
  expect(screen.getByLabelText('Precio mensual (COP)').value).toBe('59.900');
  expect(screen.getByLabelText('Precio anual (COP)').value).toBe('');
  expect(screen.getByLabelText('Documentos incluidos por año').value).toBe('300');
  expect(screen.getByLabelText('Incluye facturación electrónica').checked).toBe(true);
  expect(screen.getByLabelText('Documentos del paquete 1').value).toBe('60');
  expect(screen.getByLabelText('Precio del paquete 1').value).toBe('26.000');
  expect(screen.getByLabelText('Documentos del paquete 2').value).toBe('140');
});

it('saves the full body, with null for the empty prices and documents', async () => {
  await openEditor(0);
  type('Nombre', '  Emprendedor Plus ');
  type('Usuarios adicionales', '2');
  type('Precio mensual (COP)', '39900');
  type('Precio anual (COP)', '');
  expect(screen.getByLabelText('Documentos incluidos por año').value).toBe('');
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(updatePlanApi).toHaveBeenCalledWith('BASIC', {
    name: 'Emprendedor Plus',
    maxAdditionalUsers: 2,
    monthlyPrice: 39900,
    yearlyPrice: null,
    includedDocumentsPerYear: null,
    billingIncluded: false,
    extraPacks: [],
  }));
  await waitFor(() => expect(screen.queryByText('Guardar')).toBeNull());
  expect(getPlansApi).toHaveBeenCalledTimes(2);
});

it('sends documents, billing and packs as numbers and booleans', async () => {
  await openEditor(1);
  type('Documentos incluidos por año', '400');
  fireEvent.click(screen.getByLabelText('Incluye facturación electrónica'));
  type('Precio del paquete 2', '65000');
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(updatePlanApi).toHaveBeenCalledWith('STANDARD', {
    name: 'Negocio',
    maxAdditionalUsers: 4,
    monthlyPrice: 59900,
    yearlyPrice: null,
    includedDocumentsPerYear: 400,
    billingIncluded: false,
    extraPacks: [{ documents: 60, price: 26000 }, { documents: 140, price: 65000 }],
  }));
});

it('adds a pack row and sends it', async () => {
  await openEditor(2);
  type('Documentos incluidos por año', '1500');
  fireEvent.click(screen.getByText('Agregar paquete'));
  type('Documentos del paquete 1', '30');
  type('Precio del paquete 1', '15000');
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(updatePlanApi).toHaveBeenCalledTimes(1));
  expect(updatePlanApi.mock.calls[0][1].extraPacks).toEqual([{ documents: 30, price: 15000 }]);
});

it('removes a pack row', async () => {
  await openEditor(1);
  fireEvent.click(screen.getByLabelText('Quitar paquete 1'));
  expect(screen.queryByLabelText('Documentos del paquete 2')).toBeNull();
  expect(screen.getByLabelText('Documentos del paquete 1').value).toBe('140');
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(updatePlanApi).toHaveBeenCalledTimes(1));
  expect(updatePlanApi.mock.calls[0][1].extraPacks).toEqual([{ documents: 140, price: 60000 }]);
});

it('disables "Agregar paquete" at 5 packs', async () => {
  await openEditor(2);
  const add = screen.getByText('Agregar paquete').closest('button');
  for (let i = 0; i < 4; i += 1) fireEvent.click(add);
  expect(add.disabled).toBe(false);
  fireEvent.click(add);
  expect(screen.getByLabelText('Documentos del paquete 5')).toBeTruthy();
  expect(add.disabled).toBe(true);
  fireEvent.click(screen.getByLabelText('Quitar paquete 5'));
  expect(add.disabled).toBe(false);
});

it('refuses a blank name without calling the API', async () => {
  await openEditor(0);
  type('Nombre', '   ');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('El nombre del plan es obligatorio.')).toBeTruthy();
  expect(updatePlanApi).not.toHaveBeenCalled();
});

it('refuses duplicated pack documents without calling the API', async () => {
  await openEditor(1);
  type('Documentos del paquete 2', '60');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('Los paquetes no pueden repetir la cantidad de documentos.')).toBeTruthy();
  expect(updatePlanApi).not.toHaveBeenCalled();
});

it('refuses a pack row missing its documents or its price without calling the API', async () => {
  await openEditor(2);
  type('Documentos incluidos por año', '1500');
  fireEvent.click(screen.getByText('Agregar paquete'));
  type('Documentos del paquete 1', '30');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('Cada paquete necesita documentos y precio.')).toBeTruthy();
  expect(updatePlanApi).not.toHaveBeenCalled();
});

it('refuses billing without a number of documents without calling the API', async () => {
  await openEditor(1);
  type('Documentos incluidos por año', '');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('Indica cuántos documentos por año incluye un plan con facturación electrónica.')).toBeTruthy();
  expect(updatePlanApi).not.toHaveBeenCalled();
});

it('accepts 0 documents in a plan with billing', async () => {
  await openEditor(1);
  type('Documentos incluidos por año', '0');
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(updatePlanApi).toHaveBeenCalledTimes(1));
  expect(updatePlanApi.mock.calls[0][1].includedDocumentsPerYear).toBe(0);
});

it('refuses an empty user limit without calling the API', async () => {
  await openEditor(0);
  type('Usuarios adicionales', '');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('Los usuarios adicionales deben estar entre 0 y 1.000.')).toBeTruthy();
  expect(updatePlanApi).not.toHaveBeenCalled();
});

it('shows the backend error inside the modal and keeps it open when saving fails', async () => {
  updatePlanApi.mockRejectedValue(new Error('El precio mensual no puede ser negativo'));
  await openEditor(0);
  type('Precio mensual (COP)', '100');
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('El precio mensual no puede ser negativo')).toBeTruthy();
  expect(screen.getByText('Guardar')).toBeTruthy();
  expect(getPlansApi).toHaveBeenCalledTimes(1);
});

it('lists plans that lack the catalog fields without crashing', async () => {
  getPlansApi.mockResolvedValue([{ code: 'OLD', name: 'Antiguo', maxActiveUsers: 2, monthlyPrice: null, yearlyPrice: null }]);
  render(<PlansBento />);
  const row = (await screen.findByText('Antiguo')).closest('tr');
  expect(row.textContent).toContain('Sin facturación');
  expect(row.textContent).toContain('Sin paquetes');
});
