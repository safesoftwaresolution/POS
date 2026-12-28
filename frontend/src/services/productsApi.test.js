import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchApi } from './http';
import { createProductApi, updateMinStockApi } from './productsApi';

vi.mock('./http', () => ({ fetchApi: vi.fn() }));

beforeEach(() => vi.clearAllMocks());

const sentBody = () => JSON.parse(fetchApi.mock.calls.at(-1)[1].body);
const product = (minStock) => ({
  name: 'Arroz', internalCode: 'P-1', categoryId: 1, purchasePrice: '1000', salePrice: '1500', minStock,
});

describe('products API contracts', () => {
  it('creates a product keeping a minimum stock of 0', async () => {
    await createProductApi(product(0));
    expect(sentBody().minStock).toBe(0);
  });

  it('creates a product with the default minimum of 5 when none is given', async () => {
    await createProductApi(product(''));
    expect(sentBody().minStock).toBe(5);
  });

  it('changes only the minimum stock with a PATCH', async () => {
    await updateMinStockApi(7, 12);
    expect(fetchApi).toHaveBeenLastCalledWith('/products/7/min-stock', { method: 'PATCH', body: JSON.stringify({ minStock: 12 }) });
  });
});
