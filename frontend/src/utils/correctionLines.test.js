import { describe, expect, it } from 'vitest';
import { addLine, catalogEntries, linesTotal, toItemCommands, toLines, validLines } from './correctionLines';

const sold = toLines([{ productId: 1, productName: 'Arroz', quantity: 2, unitPrice: 1000 }]);
const [rice, pack] = catalogEntries([{
  id: 1, name: 'Arroz', salePrice: 1200, presentations: [{ id: 9, name: 'Paca', salePrice: 5000 }],
}]);

describe('correction lines', () => {
  it('adds one more to a line already sold, keeping its price', () => {
    const lines = addLine(sold, rice);
    expect(lines).toHaveLength(1);
    expect(linesTotal(lines)).toBe(3000);
  });

  it('adds a pack as its own line', () => {
    expect(linesTotal(addLine(sold, pack))).toBe(7000);
  });

  it('sends only ids and quantities', () => {
    expect(toItemCommands(sold)).toEqual([{
      productId: 1, presentationId: null, serviceId: null, comboId: null, productPromotionId: null, quantity: 2,
    }]);
  });

  it('prices weighed lines per kilo and refuses empty or fractional lists', () => {
    expect(linesTotal([{ soldByWeight: true, unitPrice: 9000, quantity: 250 }])).toBe(2250);
    expect(validLines([])).toBe(false);
    expect(validLines([{ quantity: 1.5 }])).toBe(false);
    expect(validLines(sold)).toBe(true);
  });
});
