import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import CartPanel from './CartPanel';

afterEach(cleanup);

const cart = [{ id: 1, name: 'Café', price: 9000, quantity: 1, stock: 10 }];
const promotions = [
  { id: 1, name: 'Vecino', amount: 1000 },
  { id: 2, name: 'Todo gratis', amount: 9000 },
];

const setup = (props = {}) => {
  const onPromotion = vi.fn();
  render(
    <CartPanel cart={cart} customers={[]} subtotal={9000} total={9000} onQuantity={() => {}} onClear={() => {}}
      onCheckout={() => {}} onSelectCustomer={() => {}} onCustomerQuery={() => {}} onPromotion={onPromotion} {...props} />,
  );
  return { onPromotion };
};

const button = (name) => screen.getByRole('button', { name: new RegExp(name, 'i') });

describe('CartPanel promotions', () => {
  it('shows no promotions block when the store offers none', () => {
    setup();
    expect(screen.queryByRole('group', { name: 'Promociones' })).toBeNull();
  });

  it('offers one button per promotion above the total and passes the tapped one', () => {
    const { onPromotion } = setup({ promotions });

    const group = screen.getByRole('group', { name: 'Promociones' });
    const total = screen.getByText('Total a Cobrar:');
    // The buttons come before the total in the ticket.
    expect(group.compareDocumentPosition(total) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();

    fireEvent.click(button('Vecino'));
    expect(onPromotion).toHaveBeenCalledWith(1);
  });

  it('does not offer a promotion that would take the whole ticket', () => {
    const { onPromotion } = setup({ promotions });

    expect(button('Todo gratis').disabled).toBe(true);
    fireEvent.click(button('Todo gratis'));
    expect(onPromotion).not.toHaveBeenCalled();
  });

  it('marks the chosen promotion and shows what it takes off the total', () => {
    setup({ promotions, selectedPromotionId: 1, promotionDiscount: 1000, total: 8000 });

    expect(button('Vecino').getAttribute('aria-pressed')).toBe('true');
    expect(screen.getByText('Promoción:')).toBeTruthy();
    expect(screen.getByText('−$1.000 COP')).toBeTruthy();
    expect(screen.getByText('$8.000 COP')).toBeTruthy();
  });
});

describe('CartPanel product promotions', () => {
  const offers = [
    { id: 5, name: 'Preventa', productId: 1, presentationId: null, promoPrice: '7000.00', endsOn: '2099-12-31' },
    { id: 6, name: 'Otro producto', productId: 2, presentationId: null, promoPrice: '1.00', endsOn: '2099-12-31' },
  ];

  it('lets the cashier choose the normal price or the promotion of a line that has one', () => {
    const onLinePromotion = vi.fn();
    setup({ productPromotions: offers, onLinePromotion });

    const normal = screen.getByLabelText(/Precio normal \$9\.000/);
    const promo = screen.getByLabelText(/Preventa \$7\.000/);
    expect(normal.checked).toBe(true);
    expect(screen.queryByLabelText(/Otro producto/)).toBeNull();

    fireEvent.click(promo);
    expect(onLinePromotion).toHaveBeenCalledWith('PRODUCT-1', offers[0]);
  });

  it('charges the promo price once chosen and can go back to the normal price', () => {
    const onLinePromotion = vi.fn();
    const chosen = [{ ...cart[0], quantity: 2, promotion: { id: 5, name: 'Preventa', price: 7000 } }];
    setup({ cart: chosen, productPromotions: offers, onLinePromotion });

    expect(screen.getByText('$7.000 c/u')).toBeTruthy();
    expect(screen.getByText('$14.000')).toBeTruthy();
    expect(screen.getByLabelText(/Preventa \$7\.000/).checked).toBe(true);

    fireEvent.click(screen.getByLabelText(/Precio normal/));
    expect(onLinePromotion).toHaveBeenCalledWith('PRODUCT-1', null);
  });

  it('shows no price choice when the line has no promotion offered', () => {
    setup({ productPromotions: [offers[1]], onLinePromotion: vi.fn() });
    expect(screen.queryByLabelText(/Precio normal/)).toBeNull();
  });
});

describe('CartPanel promotions by required quantity', () => {
  const pair = [{ id: 5, name: 'Par', productId: 1, presentationId: null, promoPrice: '12000.00', requiredQuantity: 2, endsOn: '2099-12-31' }];

  it('offers it under the product only once the quantity is reached', () => {
    setup({ cart: [{ ...cart[0], quantity: 1 }], productPromotions: pair, onLinePromotion: vi.fn() });
    expect(screen.queryByLabelText(/2 por/)).toBeNull();
  });

  it('says how many units take the group price', () => {
    setup({ cart: [{ ...cart[0], quantity: 3 }], productPromotions: pair, onLinePromotion: vi.fn() });
    expect(screen.getByLabelText(/2 por \$12\.000 · aplica a 2 de 3/)).toBeTruthy();
  });
});
