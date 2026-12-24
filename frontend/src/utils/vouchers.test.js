import { describe, expect, it } from 'vitest';
import { appliedPromotion, promotionCommand, promotionForm, promotionProblem, voucherNotice } from './promotions';
import { buildTicketHtml, saleToTicket } from './printTicket';

const small = { id: 1, name: 'Bono 5.000', amount: 5000, minPurchase: 50000, validUntil: '2027-01-15', blockedDates: ['2026-12-24'] };
const big = { id: 2, name: 'Bono 10.000', amount: 10000, minPurchase: 100000, validUntil: '2027-01-15', blockedDates: ['2026-12-24'] };
const vouchers = [big, small];
const day = { today: '2026-12-26' };

describe('voucherNotice', () => {
  it('says the biggest voucher the purchase reaches', () => {
    expect(voucherNotice(vouchers, 120000, day)).toEqual({ ok: true, message: 'Aplica bono de $10.000' });
    expect(voucherNotice(vouchers, 50000, day)).toEqual({ ok: true, message: 'Aplica bono de $5.000' });
  });

  it('says why none applies', () => {
    expect(voucherNotice(vouchers, 42000, day).message).toBe('No aplica bono: faltan $8.000');
    expect(voucherNotice(vouchers, 120000, { today: '2026-12-24' }).message).toBe('No aplica bono: hoy no se reciben');
    expect(voucherNotice(vouchers, 120000, { today: '2027-01-16' }).message).toBe('No aplica bono: vencido');
    expect(voucherNotice(vouchers, 120000, { ...day, hasLinePromotion: true }).message)
      .toBe('No aplica bono: hay productos en promoción');
  });

  it('stays silent without vouchers or with an empty ticket', () => {
    expect(voucherNotice([{ id: 3, name: 'Vecino', amount: 1000 }], 9000, day)).toBeNull();
    expect(voucherNotice(vouchers, 0, day)).toBeNull();
  });
});

describe('voucher first day', () => {
  const later = { ...small, validFrom: '2026-12-27' };

  it('is not offered before it and is from it on', () => {
    expect(voucherNotice([later], 60000, day).message).toBe('No aplica bono: aún no empieza');
    expect(voucherNotice([later], 60000, { today: '2026-12-27' }).ok).toBe(true);
  });
});

describe('appliedPromotion with a voucher', () => {
  it('drops the chosen voucher once the ticket stops qualifying', () => {
    expect(appliedPromotion(vouchers, 1, 50000, day)).toBe(small);
    expect(appliedPromotion(vouchers, 1, 49000, day)).toBeNull();
    expect(appliedPromotion(vouchers, 1, 50000, { today: '2026-12-24' })).toBeNull();
  });
});

describe('voucher configuration', () => {
  const form = { id: null, name: 'Bono', amount: '5000', minPurchase: '50000', validFrom: '2026-12-20', validUntil: '2027-01-15', blockedDates: '2026-12-24, 2026-12-31' };

  it('sends the terms and reads them back', () => {
    expect(promotionProblem(form)).toBeNull();
    expect(promotionCommand(form)).toEqual({
      name: 'Bono', amount: 5000, minPurchase: 50000, validFrom: '2026-12-20', validUntil: '2027-01-15', blockedDates: ['2026-12-24', '2026-12-31'],
    });
    expect(promotionForm({ id: 1, ...small }).blockedDates).toBe('2026-12-24');
  });

  it('refuses terms the server would refuse', () => {
    expect(promotionProblem({ ...form, validFrom: '2027-01-16' }))
      .toBe('La fecha inicial no puede ser posterior a la final.');
    expect(promotionProblem({ ...form, minPurchase: '5000' })).toBe('La compra mínima debe ser mayor que el valor del bono.');
    expect(promotionProblem({ ...form, minPurchase: '' })).toBe('La vigencia y los días sin bono necesitan una compra mínima.');
    expect(promotionProblem({ ...form, blockedDates: '24/12/2026' })).toBe('Escribe los días como AAAA-MM-DD, separados por comas.');
  });
});

describe('voucher on the ticket', () => {
  it('prints the voucher instead of a plain discount', () => {
    const ticket = saleToTicket({
      id: 1, totalAmount: 45000, discountAmount: 5000, voucherName: 'Bono 5.000', paymentMethod: 'CASH', items: [],
    });
    const html = buildTicketHtml(ticket, null);

    expect(html).toContain('Bono 5.000');
    expect(html).toContain('VENTA CON BONO APLICADO');
    expect(html).not.toContain('Descuento');
  });
});
