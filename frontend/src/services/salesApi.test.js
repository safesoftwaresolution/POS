import { afterEach, describe, expect, it, vi } from 'vitest';
import { createSaleApi } from './salesApi';

// Runs against the real `fetchApi` with a mocked `fetch`: what is checked is what travels over the network.
const jsonResponse = (status, body) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

afterEach(() => vi.unstubAllGlobals());

describe('createSaleApi', () => {
  it('sends the presentation of a pack line, so the server sells the pack and not one loose unit', async () => {
    const fetchMock = vi.fn(async () => jsonResponse(201, { id: 1 }));
    vi.stubGlobal('fetch', fetchMock);

    await createSaleApi({
      customerId: 1,
      items: [
        { productId: 21, presentationId: 7, serviceId: null, quantity: 2, unitPrice: 30000 },
        { productId: 21, presentationId: null, serviceId: null, quantity: 3, unitPrice: 3000 },
        { productId: null, serviceId: 4, quantity: 1, unitPrice: 15000 },
      ],
      cashReceived: 84000,
      paymentMethod: 'CASH',
    }, 'key-1');

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toMatch(/\/api\/v1\/sales$/);
    expect(JSON.parse(init.body).items).toEqual([
      { productId: 21, presentationId: 7, serviceId: null, quantity: 2, unitPrice: 30000 },
      { productId: 21, presentationId: null, serviceId: null, quantity: 3, unitPrice: 3000 },
      { productId: null, presentationId: null, serviceId: 4, quantity: 1, unitPrice: 15000 },
    ]);
  });

  it('sends the due date the cashier chose for a sale on credit', async () => {
    const fetchMock = vi.fn(async () => jsonResponse(201, { id: 2 }));
    vi.stubGlobal('fetch', fetchMock);

    await createSaleApi({
      customerId: 3,
      items: [{ productId: 21, serviceId: null, quantity: 1, unitPrice: 3000 }],
      cashReceived: 0,
      paymentMethod: 'CREDIT',
      creditDueDate: '2027-01-15',
    }, 'key-2');

    const body = JSON.parse(fetchMock.mock.calls[0][1].body);
    expect(body.paymentMethod).toBe('CREDIT');
    expect(body.creditDueDate).toBe('2027-01-15');
  });

  it('keeps a cash sale as before: no due date, CASH by default and the invoice flag as a boolean', async () => {
    const fetchMock = vi.fn(async () => jsonResponse(201, { id: 3 }));
    vi.stubGlobal('fetch', fetchMock);

    await createSaleApi({
      customerId: null,
      items: [{ productId: 21, serviceId: null, quantity: 1, unitPrice: 3000 }],
      cashReceived: 5000,
    }, 'key-3');

    const [, init] = fetchMock.mock.calls[0];
    expect(init.headers['Idempotency-Key'] ?? new Headers(init.headers).get('Idempotency-Key')).toBe('key-3');
    expect(JSON.parse(init.body)).toEqual({
      customerId: null,
      items: [{ productId: 21, presentationId: null, serviceId: null, quantity: 1, unitPrice: 3000 }],
      cashReceived: 5000,
      sendElectronicInvoice: false,
      paymentMethod: 'CASH',
      creditDueDate: null,
    });
  });
});

it('sends the total on screen, the discount and the two payments', async () => {
  const fetchMock = vi.fn(async () => jsonResponse(201, { id: 4 }));
  vi.stubGlobal('fetch', fetchMock);
  const payments = [{ paymentMethod: 'CASH', amount: 4000 }, { paymentMethod: 'NEQUI', amount: 5000 }];

  await createSaleApi({ items: [{ productId: 1, quantity: 1 }], cashReceived: 4000, totalAmount: 9000, discountAmount: 1000, payments }, 'key-4');

  expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toMatchObject({ totalAmount: 9000, discountAmount: 1000, payments });
});
