import { describe, expect, it } from 'vitest';
import {
  chooseOffer, daysLeft, linePrice, offersFor, productPromotionCommand, productPromotionForm, productPromotionProblem,
  emptyProductPromotion, lastDayOf, promotionStatus, syncLinePromotions,
} from './productPromotions';
import { toSaleLine, toSaleLines } from './cartItem';
import { ticketTotal } from './cartPricing';

const LOOSE = { id: 7, name: 'Volador', price: 2000, quantity: 3 };
const PACK = { id: 7, name: 'Volador — Caja x20', price: 30000, presentationId: 12, quantity: 2 };
const OFFERS = [
  { id: 1, name: 'Suelto', productId: 7, presentationId: null, promoPrice: '1500.00', endsOn: '2026-12-31' },
  { id: 2, name: 'Pack', productId: 7, presentationId: 12, promoPrice: '25000.00', endsOn: '2026-12-31' },
];

describe('offersFor', () => {
  it('offers a promotion only to its own product and presentation', () => {
    expect(offersFor(OFFERS, LOOSE).map((o) => o.id)).toEqual([1]);
    expect(offersFor(OFFERS, PACK).map((o) => o.id)).toEqual([2]);
    expect(offersFor(OFFERS, { id: 8, name: 'Otro', price: 1 })).toEqual([]);
  });

  it('offers none to a service or a combo even with the same id', () => {
    expect(offersFor(OFFERS, { ...LOOSE, itemType: 'SERVICE' })).toEqual([]);
    expect(offersFor(OFFERS, { ...LOOSE, itemType: 'COMBO' })).toEqual([]);
  });
});

describe('linePrice, ticketTotal and toSaleLine', () => {
  it('charges the promo price while it is chosen and sends only its id', () => {
    const chosen = chooseOffer(PACK, OFFERS[1]);
    expect(linePrice(chosen)).toBe(25000);
    expect(linePrice(PACK)).toBe(30000);
    expect(ticketTotal([chosen, LOOSE])).toBe(2 * 25000 + 3 * 2000);
    expect(toSaleLine(chosen)).toMatchObject({ productId: 7, presentationId: 12, quantity: 2, productPromotionId: 2 });
    expect(toSaleLine(PACK)).not.toHaveProperty('productPromotionId');
  });

  it('goes back to the normal price when the choice is removed', () => {
    expect(chooseOffer(chooseOffer(LOOSE, OFFERS[0]), null)).toEqual(LOOSE);
  });
});

describe('syncLinePromotions', () => {
  it('drops a promotion that is no longer offered and keeps the normal price', () => {
    const chosen = chooseOffer(LOOSE, OFFERS[0]);
    expect(syncLinePromotions([chosen], [])[0]).toEqual(LOOSE);
  });

  it('takes the new price when the offer changed and leaves the rest alone', () => {
    const chosen = chooseOffer(LOOSE, OFFERS[0]);
    const cheaper = [{ ...OFFERS[0], promoPrice: '1200.00' }];
    expect(syncLinePromotions([chosen], cheaper)[0].promotion.price).toBe(1200);
    const lines = [LOOSE, chosen];
    expect(syncLinePromotions(lines, OFFERS)[0]).toBe(LOOSE);
    expect(syncLinePromotions(lines, OFFERS)[1]).toBe(chosen);
  });
});

describe('daysLeft', () => {
  it('counts today and the last day', () => {
    expect(daysLeft({ endsOn: '2026-12-31' }, new Date(2026, 11, 20))).toBe(12);
    expect(daysLeft({ endsOn: '2026-12-20' }, new Date(2026, 11, 20))).toBe(1);
    expect(daysLeft({ endsOn: '2026-12-19' }, new Date(2026, 11, 20))).toBe(0);
  });
});

describe('management form', () => {
  const valid = { ...productPromotionForm(null), name: 'Preventa', productId: '7', promoPrice: '9000', startsOn: '2026-12-20', durationDays: '5' };

  it('builds the command with a null presentation for the loose unit', () => {
    expect(productPromotionCommand(valid)).toEqual({
      name: 'Preventa', productId: 7, presentationId: null, promoPrice: 9000, requiredQuantity: 1, startsOn: '2026-12-20', durationDays: 5,
    });
    expect(productPromotionCommand({ ...valid, presentationId: '12' }).presentationId).toBe(12);
  });

  it('warns about the first thing to fix', () => {
    expect(productPromotionProblem(valid, [])).toBeNull();
    expect(productPromotionProblem({ ...valid, name: ' ' }, [])).toMatch(/nombre/);
    expect(productPromotionProblem({ ...valid, productId: '' }, [])).toMatch(/producto/);
    expect(productPromotionProblem({ ...valid, promoPrice: '0' }, [])).toMatch(/precio/);
    expect(productPromotionProblem({ ...valid, promoPrice: '10.555' }, [])).toMatch(/decimales/);
    expect(productPromotionProblem({ ...valid, durationDays: '0' }, [])).toMatch(/días/);
    expect(productPromotionProblem({ ...valid, durationDays: '367' }, [])).toMatch(/días/);
    expect(productPromotionProblem(valid, [{ id: 9, name: 'preventa' }])).toMatch(/Ya existe/);
    expect(productPromotionProblem(valid, [{ id: null, name: 'Preventa' }])).toBeNull();
  });

  it('keeps cents and the presentation when editing', () => {
    const form = productPromotionForm({ id: 3, name: 'P', productId: 7, presentationId: 12, promoPrice: 9000.5, startsOn: '2026-12-20', durationDays: 5 });
    expect(form).toMatchObject({ id: 3, productId: '7', presentationId: '12', promoPrice: '9000.5', durationDays: '5' });
  });

  it('computes the last day from the first day and the duration', () => {
    expect(lastDayOf('2026-12-28', '3')).toBe('2026-12-30');
    expect(lastDayOf('2026-12-31', 2)).toBe('2027-01-01');
    expect(lastDayOf('', '3')).toBeNull();
    expect(lastDayOf('2026-12-28', '0')).toBeNull();
  });

  it('tells where the promotion is in time', () => {
    const p = { startsOn: '2026-12-20', endsOn: '2026-12-24' };
    expect(promotionStatus(p, new Date(2026, 11, 19))).toBe('upcoming');
    expect(promotionStatus(p, new Date(2026, 11, 24))).toBe('active');
    expect(promotionStatus(p, new Date(2026, 11, 25))).toBe('ended');
  });
});

describe('promotions by required quantity', () => {
  const PAIR = { id: 3, name: 'Par', productId: 7, presentationId: null, promoPrice: '3000.00', requiredQuantity: 2, endsOn: '2026-12-31' };

  it('charges complete groups at the group price and the rest at the normal price', () => {
    const chosen = chooseOffer(LOOSE, PAIR);
    expect(ticketTotal([chosen])).toBe(3000 + 2000);
    expect(toSaleLines(chosen)).toEqual([
      expect.objectContaining({ quantity: 2, unitPrice: 1500, productPromotionId: 3 }),
      expect.objectContaining({ quantity: 1, unitPrice: 2000 }),
    ]);
    expect(toSaleLines(chosen)[1]).not.toHaveProperty('productPromotionId');
  });

  it('charges the normal price while there is no complete group', () => {
    const one = { ...chooseOffer(LOOSE, PAIR), quantity: 1 };
    expect(ticketTotal([one])).toBe(2000);
    expect(linePrice(one)).toBe(2000);
    expect(toSaleLines(one)).toEqual([expect.not.objectContaining({ productPromotionId: 3 })]);
  });

  it('asks for a whole required quantity whose group price splits to the cent', () => {
    const form = { ...emptyProductPromotion(), name: 'Par', productId: '7', promoPrice: '10000', requiredQuantity: '3' };
    expect(productPromotionProblem(form)).toContain('exacto');
    expect(productPromotionProblem({ ...form, requiredQuantity: '0' })).toContain('cantidad');
    expect(productPromotionCommand({ ...form, requiredQuantity: '2' }).requiredQuantity).toBe(2);
  });
});
