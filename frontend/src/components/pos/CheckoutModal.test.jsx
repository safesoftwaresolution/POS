// @vitest-environment jsdom
import React, { useState } from 'react';
import { render, screen, fireEvent, cleanup } from '@testing-library/react';
import { afterEach, expect, test } from 'vitest';
import CheckoutModal from './CheckoutModal';
import { checkoutAmounts } from '../../utils/checkout';

afterEach(cleanup);

const methods = [{ code: 'CASH', label: 'Efectivo' }, { code: 'NEQUI', label: 'Nequi' }];

function Checkout({ method }) {
  const [split, setSplit] = useState(null);
  const [cash, setCash] = useState('');
  const amounts = checkoutAmounts({ subtotal: 120000, method, split, cashGiven: Number(cash) || 0 });
  return (
    <CheckoutModal total={amounts.total} itemCount={1} customers={[]} paymentMethods={methods}
      selectedPaymentMethod={method} billing={{ active: true, environment: 'SANDBOX' }}
      cashTendered={cash} onCashTenderedChange={setCash} split={split} onSplitChange={setSplit}
      payments={amounts.payments} splitValid={amounts.splitValid} cashDue={amounts.cashDue} />
  );
}

test('a cash part of a non-cash sale is taken as exact: no cash received is asked', () => {
  render(<Checkout method="NEQUI" />);
  fireEvent.click(screen.getByText('Pagar con varios medios'));
  const part = screen.getByLabelText('Valor del medio 2');
  part.focus();

  fireEvent.change(part, { target: { value: '9' } });

  expect(screen.queryByLabelText('Efectivo recibido')).toBeNull();
  expect(document.activeElement).toBe(part);
  expect(screen.getByRole('button', { name: /Confirmar cobro/ }).disabled).toBe(false);
});

test('a cash sale opens with the cursor in the cash received', () => {
  render(<Checkout method="CASH" />);

  expect(document.activeElement).toBe(screen.getByLabelText('Efectivo recibido'));
});
