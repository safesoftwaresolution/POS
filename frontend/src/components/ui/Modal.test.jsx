import React from 'react';
import { afterEach, expect, it } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import Modal from './Modal';

afterEach(cleanup);

// A `.bento-card` moves on hover, and a transformed ancestor traps `position: fixed`: the dialog jumped and flickered.
it('renders outside the card that opened it', () => {
  render(<div className="bento-card"><Modal title="Abrir mi caja" onClose={() => {}}>x</Modal></div>);
  expect(screen.getByRole('dialog').parentElement).toBe(document.body);
});
