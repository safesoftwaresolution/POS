import { expect, it } from 'vitest';
import { groupStores } from './storeGroups';

const stores = [{ id: 2 }, { id: 1 }, { id: 3 }, { id: 5 }];
const usage = {
  2: { mainStoreId: 1, mainStoreName: 'Padre' },
  3: { mainStoreId: 1, mainStoreName: 'Padre' },
  5: { mainStoreId: 4, mainStoreName: 'Otro' },
};

it('puts each branch under its main store and keeps the order of the rest', () => {
  expect(groupStores(stores, usage)).toEqual([
    { store: { id: 1 }, branches: [{ id: 2 }, { id: 3 }], mainStoreName: null },
    { store: { id: 5 }, branches: [], mainStoreName: 'Otro' },
  ]);
});

it('lists everything flat while the usage is not loaded', () => {
  expect(groupStores(stores, {}).map((g) => g.store.id)).toEqual([2, 1, 3, 5]);
});
