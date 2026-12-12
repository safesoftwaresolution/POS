import { describe, expect, it } from 'vitest';
import {
  EMPTY_PROMOTION, MAX_NAME_LENGTH, appliedPromotion, promotionCommand, promotionForm, promotionProblem,
} from './promotions';

const vecino = { id: 1, name: 'Vecino', amount: 1000 };
const frecuente = { id: 2, name: 'Cliente frecuente', amount: 2500 };
const saved = [vecino, frecuente];

describe('promotionForm', () => {
  it('starts empty for a new promotion', () => {
    expect(promotionForm()).toEqual(EMPTY_PROMOTION);
  });

  it('preserves the saved amount when editing, including cents', () => {
    expect(promotionForm({ id: 2, name: 'Cliente frecuente', amount: 2500.50 }))
      .toEqual({ id: 2, name: 'Cliente frecuente', amount: '2500.5' });
  });
});

describe('promotionProblem', () => {
  it('accepts a valid promotion', () => {
    expect(promotionProblem({ id: null, name: 'Nueva', amount: '500' }, saved)).toBeNull();
  });

  it('asks for the name first', () => {
    expect(promotionProblem({ id: null, name: '   ', amount: '' }, saved)).toBe('Indica el nombre de la promoción.');
  });

  it('limits the name length', () => {
    expect(promotionProblem({ id: null, name: 'x'.repeat(MAX_NAME_LENGTH + 1), amount: '500' }, saved))
      .toBe(`El nombre admite máximo ${MAX_NAME_LENGTH} caracteres.`);
  });

  it('refuses a repeated name ignoring case and spaces, except the promotion itself', () => {
    expect(promotionProblem({ id: null, name: ' VECINO ', amount: '500' }, saved)).toBe('Ya existe una promoción con ese nombre.');
    expect(promotionProblem({ id: 1, name: 'vecino', amount: '500' }, saved)).toBeNull();
  });

  it('needs an amount greater than zero', () => {
    const message = 'Indica el valor a descontar (mayor que cero).';
    expect(promotionProblem({ id: null, name: 'Nueva', amount: '' }, saved)).toBe(message);
    expect(promotionProblem({ id: null, name: 'Nueva', amount: '0' }, saved)).toBe(message);
  });

  it('accepts no more than two decimal places', () => {
    expect(promotionProblem({ id: null, name: 'Nueva', amount: '0.01' }, saved)).toBeNull();
    expect(promotionProblem({ id: null, name: 'Nueva', amount: '0.001' }, saved)).toBeTruthy();
  });
});

describe('promotionCommand', () => {
  it('sends the trimmed name and the amount as a number', () => {
    expect(promotionCommand({ id: null, name: '  Vecino ', amount: '1500' })).toEqual({ name: 'Vecino', amount: 1500 });
  });
});

describe('appliedPromotion', () => {
  it('is the chosen promotion while it is below the ticket subtotal', () => {
    expect(appliedPromotion(saved, 2, 9000)).toBe(frecuente);
  });

  it('is nothing when none is chosen, it no longer exists or it would leave the ticket at zero', () => {
    expect(appliedPromotion(saved, null, 9000)).toBeNull();
    expect(appliedPromotion(saved, 99, 9000)).toBeNull();
    expect(appliedPromotion(saved, 2, 2500)).toBeNull();
    expect(appliedPromotion(saved, 2, 0)).toBeNull();
  });
});
