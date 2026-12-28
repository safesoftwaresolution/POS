import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import StoreIdentity from './StoreIdentity';

const state = vi.hoisted(() => ({ business: null, storeName: null }));
vi.mock('../../hooks/useBusiness', () => ({ default: () => ({ business: state.business }) }));
vi.mock('../../hooks/useStoreTemplate', () => ({ default: () => ({ storeName: state.storeName }) }));
vi.mock('./BranchSwitcher', () => ({ default: () => <button type="button">selector</button> }));
afterEach(cleanup);

it('names the store of a user without branches', () => {
  state.business = null;
  state.storeName = 'Tienda Centro';
  render(<StoreIdentity />);
  expect(screen.getByText('Tienda Centro')).toBeTruthy();
});

it('gives the owner of several branches the switcher instead', () => {
  state.business = { branches: [{ storeId: 1 }, { storeId: 2 }] };
  render(<StoreIdentity />);
  expect(screen.getByText('selector')).toBeTruthy();
});
