import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import ProductCatalog from './ProductCatalog';
import { ITEM_PRODUCT } from '../../utils/cartItem';
import { catalogEntries } from '../../utils/posCatalog';

afterEach(cleanup);

const dozen = { id: 5, name: 'Docena', unitsPerPresentation: 12, salePrice: 30000, barcode: null };
const rocket = (stock) => ({
  id: 9, itemType: ITEM_PRODUCT, name: 'Volador', internalCode: 'VOL-1', categoryName: 'Pólvora',
  salePrice: 3000, quantityAvailable: stock, minStock: 0, presentations: [dozen],
});

const setup = (stock, props = {}) => {
  const onAdd = vi.fn();
  render(
    <ProductCatalog
      inputRef={{ current: null }}
      searchQuery=""
      onSearchChange={() => {}}
      onSearchKeyDown={() => {}}
      categories={['Todos']}
      selectedCategory="Todos"
      onSelectCategory={() => {}}
      entries={catalogEntries([rocket(stock)])}
      loading={false}
      onAdd={onAdd}
      {...props}
    />,
  );
  return { onAdd };
};

const card = (name) => screen.getByRole('button', { name }).textContent;

describe('ProductCatalog', () => {
  it('draws no image at all when the store turned pictures off, and keeps stock and pack marks', () => {
    const entries = catalogEntries([{ ...rocket(11), imageUrl: 'https://cdn.example.test/volador.jpg' }]);
    setup(11, { entries, showImages: false });
    expect(document.querySelector('img')).toBeNull();
    expect(card('Agregar Volador')).toContain('Stock: 11');
    expect(card('Agregar Volador — Docena')).toContain('Agotado');
  });

  it('draws the picture by default', () => {
    setup(11, { entries: catalogEntries([{ ...rocket(11), imageUrl: 'https://cdn.example.test/volador.jpg' }]) });
    expect(document.querySelector('img')).not.toBeNull();
  });

  it('shows the stock only on the product: a pack sells from that same stock and has none of its own', () => {
    setup(144);
    expect(card('Agregar Volador')).toContain('Stock: 144');
    expect(card('Agregar Volador — Docena')).not.toContain('Stock');
  });

  it('counts the product stock in loose units only, without reading it in packs', () => {
    setup(150);
    expect(card('Agregar Volador')).not.toContain('Docena');
    expect(card('Agregar Volador')).not.toContain('sueltas');
  });

  it('titles a pack card with the pack name and names its product below', () => {
    setup(144);
    const pack = screen.getByRole('button', { name: 'Agregar Volador — Docena' });
    expect(within(pack).getByRole('heading').textContent).toBe('Docena');
    expect(pack.textContent).toContain('Volador · 12 uds');
    const product = screen.getByRole('button', { name: 'Agregar Volador' });
    expect(within(product).getByRole('heading').textContent).toBe('Volador');
  });

  it('adds the pack, linked to its product, when its card is tapped', () => {
    const { onAdd } = setup(144);
    fireEvent.click(screen.getByRole('button', { name: 'Agregar Volador — Docena' }));
    expect(onAdd).toHaveBeenCalledWith(expect.objectContaining({ id: 9 }), dozen);
  });

  it('marks the stock as low only at or below the product minimum, and takes a minimum of 0 as 0', () => {
    const stockBadge = () => within(screen.getByRole('button', { name: 'Agregar Volador' })).getByText('Stock: 3');
    setup(3);
    expect(stockBadge().className).not.toContain('bg-amber-500');
    cleanup();
    setup(3, { entries: catalogEntries([{ ...rocket(3), minStock: 5 }]) });
    expect(stockBadge().className).toContain('bg-amber-500');
  });

  it('pins a product from its card, without adding it to the ticket, and offers no pin on packs', () => {
    const onTogglePin = vi.fn();
    const { onAdd } = setup(144, { onTogglePin });
    const pin = screen.getByRole('button', { name: 'Fijar Volador al principio' });
    expect(pin.getAttribute('aria-pressed')).toBe('false');
    fireEvent.click(pin);
    expect(onTogglePin).toHaveBeenCalledWith(expect.objectContaining({ id: 9 }));
    expect(onAdd).not.toHaveBeenCalled();
    expect(screen.queryByRole('button', { name: /Fijar .*Docena/ })).toBeNull();
  });

  it('shows a pinned product as pressed, even when it is sold out, and offers no pin on services', () => {
    const entries = catalogEntries([
      { ...rocket(0), pinned: true },
      { id: 3, itemType: 'SERVICE', name: 'Corte', code: 'SRV-1', price: 1000 },
    ]);
    setup(0, { entries, onTogglePin: vi.fn() });
    const pin = screen.getByRole('button', { name: 'Quitar Volador de los fijados' });
    expect(pin.getAttribute('aria-pressed')).toBe('true');
    expect(pin.disabled).toBe(false);
    expect(screen.queryByRole('button', { name: /Fijar Corte/ })).toBeNull();
  });

  it('still marks a pack as sold out when the stock does not fill one', () => {
    setup(11);
    const pack = screen.getByRole('button', { name: 'Agregar Volador — Docena' });
    expect(pack.textContent).toContain('Agotado');
    expect(pack.disabled).toBe(true);
  });
});
