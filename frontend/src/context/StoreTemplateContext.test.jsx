import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { StoreTemplateProvider } from './StoreTemplateContext';
import useStoreTemplate from '../hooks/useStoreTemplate';
import { getOwnStoreTemplateApi } from '../services/storesApi';

const state = vi.hoisted(() => ({ role: 'ADMINISTRATOR' }));
vi.mock('../services/storesApi', () => ({ getOwnStoreTemplateApi: vi.fn() }));
vi.mock('../hooks/useAuth', () => ({ default: () => ({ user: { role: state.role } }) }));

function Probe() {
  const { showPos, loading } = useStoreTemplate();
  return <p>{loading ? 'cargando' : String(showPos)}</p>;
}
const mount = () => render(<StoreTemplateProvider><Probe /></StoreTemplateProvider>);

afterEach(cleanup);

it.each([
  ['ADMINISTRATOR', { templates: ['RETAIL'], usesPos: false }, 'false'],
  ['ADMINISTRATOR', { templates: ['RETAIL'], usesPos: true }, 'true'],
  ['ADMINISTRATOR', { templates: ['RETAIL'] }, 'true'],
  ['SELLER', { templates: ['RETAIL'], usesPos: false }, 'true'],
])('%s with %o sees the point of sale: %s', async (role, response, expected) => {
  state.role = role;
  getOwnStoreTemplateApi.mockResolvedValue(response);
  mount();
  expect(await screen.findByText(expected)).toBeTruthy();
});
