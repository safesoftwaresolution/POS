import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import BranchHouses from './BranchHouses';

const branches = [
  { storeId: 1, name: 'Principal', status: 'ACTIVE', main: true },
  { storeId: 2, name: 'Norte', status: 'PENDING_VERIFICATION', main: false },
];

afterEach(cleanup);

it('draws one house per branch with its name and marks the current one', () => {
  render(<BranchHouses branches={branches} activeStoreId={1} onSelect={vi.fn()} />);
  expect(screen.getAllByRole('button')).toHaveLength(2);
  expect(screen.getByRole('button', { name: /Principal/ }).getAttribute('aria-current')).toBe('true');
  expect(screen.getByText('Aquí estás')).toBeTruthy();
  expect(screen.getByText('En revisión')).toBeTruthy();
});

it('selecting another branch calls onSelect with it; the current one does nothing', () => {
  const onSelect = vi.fn();
  render(<BranchHouses branches={branches} activeStoreId={1} onSelect={onSelect} />);
  fireEvent.click(screen.getByRole('button', { name: /Principal/ }));
  expect(onSelect).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole('button', { name: /Norte/ }));
  expect(onSelect).toHaveBeenCalledWith(branches[1]);
});

it('locks every house while a switch is in progress and shows which one is loading', () => {
  render(<BranchHouses branches={branches} activeStoreId={1} switchingTo={2} onSelect={vi.fn()} />);
  expect(screen.getByRole('button', { name: /Norte/ }).disabled).toBe(true);
  expect(screen.getByText('Entrando...')).toBeTruthy();
});
