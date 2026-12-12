import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import App from './App';

// A lazy page whose chunk cannot be fetched, as happens after a redeploy renames the hashed files.
vi.mock('./pages/public/SupportPage', () => {
  throw new TypeError('Failed to fetch dynamically imported module');
});
vi.mock('./pages/backoffice/StoresBento', () => {
  throw new TypeError('Failed to fetch dynamically imported module');
});
vi.mock('./pages/backoffice/BillingBento', () => ({ default: () => <h1>Billing page</h1> }));

beforeEach(() => {
  localStorage.clear();
  // React and jsdom log every error a boundary catches.
  vi.spyOn(console, 'error').mockImplementation(() => {});
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const openAt = (path) => {
  window.history.pushState({}, '', path);
  render(<App />);
};

const signInAsSuperAdmin = () => {
  localStorage.setItem('pos_user', JSON.stringify({ username: 'root', role: 'SUPER_ADMIN', fullName: 'Root' }));
};

const reloadButton = () => screen.findByRole('button', { name: 'Recargar' });

it('shows a message and a reload button when a public page chunk fails to load', async () => {
  openAt('/support');

  expect(await reloadButton()).toBeTruthy();
  expect(screen.getByRole('alert').textContent).toContain('No pudimos cargar esta pantalla');
});

it('keeps the layout usable when a page chunk fails inside it, and recovers on another route', async () => {
  signInAsSuperAdmin();
  openAt('/backoffice');

  expect(await reloadButton()).toBeTruthy();
  expect(screen.getByText('Panel de Super Administración')).toBeTruthy();

  fireEvent.click(screen.getAllByRole('link', { name: /facturación/i })[0]);

  expect(await screen.findByText('Billing page')).toBeTruthy();
  expect(screen.queryByRole('alert')).toBeNull();
});
