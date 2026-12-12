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
