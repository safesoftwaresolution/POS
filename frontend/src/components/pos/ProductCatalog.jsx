import React, { memo, useCallback, useEffect, useRef } from 'react';
import { Gift, Search, Package, Pin, Plus, ScanLine, Sparkles } from 'lucide-react';
import { isCombo, isService } from '../../utils/cartItem';
import { isLowStock } from '../../utils/stockCheck';

// A card is an item of the catalog or, with `presentation`, one of its packs ("Caja x12"): a pack has its own card and
// price but sells from the product's stock, so only the product shows the stock, in loose units; a pack is sold out
// when that stock does not fill one.
const ProductCard = memo(function ProductCard({ product, presentation = null, onAdd, onTogglePin, showImage }) {
  const service = isService(product);
  const combo = isCombo(product);
  const stockVal = product.quantityAvailable ?? product.stock ?? 0;
  const factor = presentation?.unitsPerPresentation ?? 1;
  const available = service ? Infinity : Math.floor(stockVal / factor);
  const lowStock = !presentation && isLowStock(product);
  const isOut = !service && available <= 0;
  const priceVal = presentation ? presentation.salePrice : (product.salePrice || product.price || 0);
  const label = presentation ? `${product.name} — ${presentation.name}` : product.name;

  const stockBadge = service ? (
    <span className="text-[10px] font-bold px-1.5 py-0.5 rounded-lg bg-brand text-white shadow-sm">Servicio</span>
  ) : isOut ? (
    <span className="text-[10px] font-bold px-1.5 py-0.5 rounded-lg bg-rose-500 text-white shadow-sm">Agotado</span>
  ) : lowStock ? (
    <span className="text-[10px] font-bold px-1.5 py-0.5 rounded-lg bg-amber-500 text-white shadow-sm">Stock: {stockVal}</span>
  ) : presentation ? null : (
    // A pack has no stock of its own (it sells from the product's): only "Agotado" when it does not fill one.
    <span className="text-[10px] font-medium px-1.5 py-0.5 rounded-lg bg-white/90 dark:bg-black/60 text-ink shadow-xs">
      Stock: {stockVal}
    </span>
  );
  // A combo shows how many its products' stock fills (`withComboStock`); it has no stock of its own.
  const packBadge = (presentation || combo) && (
    <span className="text-[10px] font-bold px-1.5 py-0.5 rounded-lg bg-brand text-white shadow-sm">{combo ? 'Combo' : 'Paquete'}</span>
  );
  // A combo's chip ("Combos") would repeat its "Combo" badge.
  const categoryBadge = !combo && product.categoryName && (
    <span className="block max-w-full truncate text-[10px] font-medium px-1.5 py-0.5 rounded-lg bg-[#0A0A0A]/80 text-white">
      {product.categoryName}
    </span>
  );

  // Only products can be pinned, from their own card: their packs follow them to the top.
  const pinnable = Boolean(onTogglePin) && !presentation && !service && !combo;

  return (
    <div
      style={{ contentVisibility: 'auto', containIntrinsicSize: showImage ? 'auto 260px' : 'auto 140px' }}
      className={`relative flex flex-col rounded-2xl bg-card border border-line hover:border-ink ${isOut ? 'opacity-60' : ''}`}
    >
    <button
      aria-label={`Agregar ${label}`}
      onClick={() => !isOut && onAdd(product, presentation)}
      disabled={isOut}
      className={`group relative flex flex-1 flex-col justify-between text-left p-3 active:scale-[0.98] ${
        isOut ? 'cursor-not-allowed' : 'cursor-pointer'
      }`}
    >
      {showImage ? (
        <div className="w-full aspect-square rounded-xl overflow-hidden bg-page mb-2 relative">
          {product.imageUrl ? (
            <img
              src={product.imageUrl}
              alt={label}
              loading="lazy"
              decoding="async"
              className="w-full h-full object-cover"
            />
          ) : (
            <div className="w-full h-full flex items-center justify-center">
              {combo ? <Gift className="w-8 h-8 text-gray-300 dark:text-gray-600" />
                : service ? <Sparkles className="w-8 h-8 text-gray-300 dark:text-gray-600" />
                  : <Package className="w-8 h-8 text-gray-300 dark:text-gray-600" />}
            </div>
          )}
          <div className="absolute top-1.5 right-1.5">{stockBadge}</div>
          {packBadge && <div className="absolute top-1.5 left-1.5">{packBadge}</div>}
          {categoryBadge && <div className="absolute bottom-1.5 inset-x-1.5 flex">{categoryBadge}</div>}
        </div>
      ) : (
        <div className="flex flex-wrap items-center gap-1 mb-2">
          {packBadge}
          {stockBadge}
          {categoryBadge}
        </div>
      )}

      <div className="flex-1 flex flex-col justify-between">
        <div>
          {/* A pack is titled with its own name: its product goes below, which ties it to that stock. */}
          <h4 className="text-sm font-bold text-ink line-clamp-2 leading-snug">{presentation ? presentation.name : product.name}</h4>
          {presentation ? (
            <span className="block text-[11px] font-bold text-brand truncate">
              {product.name} · {factor} uds
            </span>
          ) : combo ? (
            <span className="block text-[11px] font-semibold text-ink-muted line-clamp-2">
              {product.components.map((c) => `${c.quantity}× ${c.presentationName ?? c.productName}`).join(' · ')}
            </span>
          ) : (
            <span className="text-[11px] font-mono text-ink-muted">
              {service
                ? `${product.code}${product.durationMinutes ? ` · ${product.durationMinutes} min` : ''}`
                : product.internalCode}
            </span>
          )}
        </div>

        <div className="mt-2 pt-2 border-t border-[#F5F5F3] dark:border-line flex items-center justify-between">
          <span className="text-lg font-extrabold text-ink font-mono tracking-tight">${priceVal.toLocaleString('es-CO')}</span>
          <div className="w-8 h-8 rounded-xl bg-page group-hover:bg-solid group-hover:text-solid-ink flex items-center justify-center transition-colors shrink-0">
            <Plus className="w-3.5 h-3.5" />
          </div>
        </div>
      </div>
    </button>
      {pinnable && (
        // Outside the add button: pinning never adds to the ticket, and a sold out product can still be pinned.
        <button
          type="button"
          onClick={() => onTogglePin(product)}
          aria-pressed={Boolean(product.pinned)}
          aria-label={product.pinned ? `Quitar ${product.name} de los fijados` : `Fijar ${product.name} al principio`}
          title={product.pinned ? 'Quitar de los fijados' : 'Fijar al principio'}
          className={`absolute w-7 h-7 rounded-lg flex items-center justify-center shadow-sm cursor-pointer ${
            showImage ? 'top-4 left-4' : 'top-2 right-2'
          } ${product.pinned ? 'bg-brand text-white' : 'bg-card/90 text-ink-muted hover:text-ink border border-line'}`}
        >
          <Pin className={`w-3.5 h-3.5 ${product.pinned ? 'fill-current' : ''}`} />
        </button>
      )}
    </div>
  );
});

/**
 * Columna izquierda del POS: buscador / lector de códigos, chips de categoría y grilla. `entries` viene de
 * `catalogEntries`: cada producto o servicio y, aparte, cada paquete de un producto.
 */
export default function ProductCatalog({
  inputRef, searchQuery, onSearchChange, onSearchKeyDown,
  categories, selectedCategory, onSelectCategory,
  entries, loading, onAdd, onTogglePin, onOpenScanner, showImages = true,
}) {
  // `onAdd` cambia con cada cambio del ticket; las tarjetas reciben una función estable para no redibujarse.
  const onAddRef = useRef(onAdd);
  useEffect(() => { onAddRef.current = onAdd; }, [onAdd]);
  const stableOnAdd = useCallback((product, presentation) => onAddRef.current(product, presentation), []);
  const onTogglePinRef = useRef(onTogglePin);
  useEffect(() => { onTogglePinRef.current = onTogglePin; }, [onTogglePin]);
  const stableOnTogglePin = useCallback((product) => onTogglePinRef.current(product), []);

  return (
    <div className="flex flex-col gap-4 lg:h-full lg:overflow-hidden lg:pt-8 lg:pl-8 lg:pr-4">
      <div className="flex gap-2 shrink-0">
      <div className="relative flex-1">
        <Search className="w-4 h-4 text-ink-muted absolute left-4 top-1/2 -translate-y-1/2" />
        <input
          ref={inputRef}
          type="text"
          value={searchQuery}
          onChange={(e) => onSearchChange(e.target.value)}
          onKeyDown={onSearchKeyDown}
          placeholder="Buscar productos por nombre, SKU o código de barra..."
          className="w-full h-12 pl-11 pr-16 bg-card rounded-2xl border border-line text-xs font-semibold focus:outline-none focus:border-ink text-ink placeholder-gray-400 dark:placeholder-gray-500 shadow-[0_2px_8px_rgba(0,0,0,0.02)] transition-all"
        />
        {searchQuery && (
          <button
            onClick={() => onSearchChange('')}
            className="absolute right-4 top-1/2 -translate-y-1/2 text-[10px] font-bold text-ink-muted hover:text-ink-soft px-2 py-0.5 rounded-full bg-gray-100 dark:bg-line cursor-pointer"
          >
            Limpiar
          </button>
        )}
      </div>
      {onOpenScanner && (
        <button
          type="button"
          onClick={onOpenScanner}
          aria-label="Escanear con la cámara"
          className="lg:hidden h-12 w-12 shrink-0 rounded-2xl bg-solid text-solid-ink flex items-center justify-center active:scale-95 transition-all cursor-pointer"
        >
          <ScanLine className="w-5 h-5" />
        </button>
      )}
      </div>

      {/* En el telefono las categorias van en un desplegable: como chips obligan a deslizar de lado. */}
      <select
        aria-label="Categoría"
        value={selectedCategory}
        onChange={(e) => onSelectCategory(e.target.value)}
        className="md:hidden shrink-0 w-full h-12 px-4 bg-card rounded-2xl border border-line text-xs font-semibold text-ink focus:outline-none focus:border-ink cursor-pointer"
      >
        {categories.map(cat => <option key={cat} value={cat}>{cat}</option>)}
      </select>

      <div className="hidden md:flex shrink-0 items-center gap-2 overflow-x-auto pb-1 no-scrollbar">
        {categories.map(cat => (
          <button
            key={cat}
            onClick={() => onSelectCategory(cat)}
            className={`px-4 py-2 rounded-xl text-xs font-semibold whitespace-nowrap transition-all duration-150 border cursor-pointer ${
              selectedCategory === cat
                ? 'bg-solid text-solid-ink border-transparent shadow-sm'
                : 'bg-card text-ink-soft border-line hover:border-line-strong hover:text-ink'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      <div className="flex-1 lg:overflow-y-auto lg:pr-1 lg:pb-8">
        {loading ? (
          <div className="py-12 text-center text-xs font-bold text-ink-muted">Cargando catálogo real de productos...</div>
        ) : entries.length === 0 ? (
          <div className="py-12 text-center space-y-3 bg-gray-50/50 dark:bg-white/5 rounded-3xl border border-dashed border-line">
            <Package className="w-12 h-12 text-gray-300 dark:text-gray-600 mx-auto stroke-1" />
            <p className="text-xs font-bold text-ink">No hay productos ni servicios en el catálogo</p>
            <p className="text-[11px] text-ink-muted">Ve al módulo de productos o de servicios para registrar lo que vendes</p>
          </div>
        ) : (
          <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-4 gap-3">
            {entries.map(({ key, item, presentation }) => (
              <ProductCard key={key} product={item} presentation={presentation} onAdd={stableOnAdd} onTogglePin={onTogglePin ? stableOnTogglePin : undefined} showImage={showImages} />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
