import React from 'react';
import { ShoppingCart, Trash2, Plus, Minus, Banknote, X } from 'lucide-react';
import { cartKey, isCombo, isService } from '../../utils/cartItem';
import { isGeneralCustomer } from '../../utils/credit';
import { daysLeft, linePrice, lineTotal, offersFor, promotedQuantity, requiredOf } from '../../utils/productPromotions';
import CustomerSearch from './CustomerSearch';
import QuantityInput from './QuantityInput';
import { isVoucher, voucherBlock, voucherNotice } from '../../utils/promotions';

const money = (n) => n.toLocaleString('es-CO');

/**
 * Ticket de venta (columna derecha en desktop, drawer inferior en mobile): cliente asignado,
 * líneas con stepper de cantidad, totales y botón de cobro. `scanner` es el escáner de cámara
 * que se muestra arriba del ticket en mobile. `assistant` es la barra del asistente de caja (va sobre los totales) y
 * `confirmation`, cuando existe, ocupa el lugar del botón de cobro: la venta dictada se confirma aquí mismo.
 * `promotions` son las promociones encendidas del local: un botón por cada una encima del total a cobrar; tocar la
 * elegida otra vez la quita (`onPromotion` recibe su id). `productPromotions` son las promociones de precio fijo
 * vigentes hoy: una línea de ese producto o presentación muestra un check para venderla al precio normal o con la
 * promoción (`onLinePromotion(clave, promoción | null)`).
 */
export default function CartPanel({
  cart, shortages = {}, customers, selectedCustomer, onSelectCustomer,
  subtotal, total, onNewCustomer, mobileOpen, scanner, assistant, confirmation, onCloseMobile, onClear, onQuantity, onCheckout,
  customerQuery = '', onCustomerQuery, heldTickets = [], onHold, onResume,
  promotions = [], selectedPromotionId = null, promotionDiscount = 0, onPromotion,
  productPromotions = [], onLinePromotion,
}) {
  const hasShortage = Object.keys(shortages).length > 0;
  const voucherContext = { hasLinePromotion: cart.some((line) => promotedQuantity(line) > 0) };
  const notice = voucherNotice(promotions, subtotal, voucherContext);
  const selectedVoucher = isVoucher(promotions.find((p) => p.id === selectedPromotionId));
  return (
    <div className={
      mobileOpen
        ? 'fixed inset-0 z-50 bg-black/60 backdrop-blur-xs flex flex-col justify-end lg:static lg:bg-transparent lg:z-auto'
        : 'hidden lg:flex lg:h-full'
    }>
      <div className="w-full lg:w-[380px] xl:w-[440px] shrink-0 bg-card lg:border-l border-line flex flex-col lg:h-full max-h-[85vh] lg:max-h-none rounded-t-3xl lg:rounded-none shadow-xl lg:shadow-none overflow-y-auto">

        <div className="shrink-0 flex items-center justify-between p-5 [@media(max-height:700px)]:py-2.5 border-b border-line">
          <div className="flex items-center gap-2.5">
            <div className="p-2.5 bg-solid text-brand rounded-2xl shadow-xs">
              <ShoppingCart className="w-5 h-5" />
            </div>
            <div>
              <h2 className="font-extrabold text-sm text-ink">Ticket de Venta</h2>
              <p className="text-[11px] text-ink-muted font-semibold">{cart.length} {cart.length === 1 ? 'ítem agregado' : 'ítems agregados'}</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            {cart.length > 0 && onHold && (
              <button
                type="button"
                onClick={onHold}
                className="text-xs font-extrabold text-ink-soft hover:text-ink px-2.5 py-1 rounded-xl border border-line cursor-pointer"
              >
                En espera
              </button>
            )}
            {cart.length > 0 && (
              <button
                onClick={onClear}
                className="text-xs font-extrabold text-red-600 dark:text-red-400 hover:text-red-700 dark:hover:text-red-300 flex items-center gap-1 bg-red-50 dark:bg-red-950/30 px-2.5 py-1 rounded-xl border border-red-100 dark:border-red-800/40 cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" /> Vaciar
              </button>
            )}
            <button onClick={onCloseMobile} className="lg:hidden p-1.5 text-ink-muted hover:text-ink-soft cursor-pointer">
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {heldTickets.length > 0 && (
          <div className="shrink-0 flex flex-wrap items-center gap-1.5 px-4 py-2 border-b border-line">
            <span className="text-[11px] font-bold text-ink-soft">En espera:</span>
            {heldTickets.map((ticket) => (
              <button
                key={ticket.id}
                type="button"
                onClick={() => onResume(ticket.id)}
                className="text-[11px] font-extrabold text-brand bg-brand/10 px-2 py-1 rounded-lg cursor-pointer"
              >
                {ticket.time} · {ticket.lines.length} {ticket.lines.length === 1 ? 'ítem' : 'ítems'}
              </button>
            ))}
          </div>
        )}

        {/* Escáner (solo mobile): sigue activo dentro del ticket para agregar productos sin cerrarlo. */}
        {scanner && mobileOpen && <div className="shrink-0 lg:hidden p-3 border-b border-line">{scanner}</div>}

        <div className="shrink-0 bg-gray-50 dark:bg-white/5 p-4 [@media(max-height:700px)]:py-2 border-b border-line space-y-2">
          <div className="flex items-center justify-between text-xs font-bold text-ink-soft">
            <span>Cliente Asignado:</span>
            <button
              type="button"
              onClick={onNewCustomer}
              className="flex items-center gap-1 px-2 py-1 rounded-lg text-[11px] text-brand font-extrabold hover:bg-brand/10 cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" /> Nuevo cliente
            </button>
          </div>
          {onCustomerQuery && <CustomerSearch value={customerQuery} onChange={onCustomerQuery} />}
          <select
            value={selectedCustomer?.id || ''}
            onChange={(e) => onSelectCustomer(customers.find(c => c.id === parseInt(e.target.value)) ?? null)}
            className="w-full bg-card border border-line rounded-xl p-2 text-xs font-bold text-ink focus:outline-none focus:border-ink"
          >
            {!customers.some(isGeneralCustomer) && <option value="">Cliente General (Mostrador)</option>}
            {(
              customers.map(c => (
                <option key={c.id} value={c.id}>
                  {c.fullName || c.name} ({c.identification || 'Consumidor Final'})
                </option>
              ))
            )}
          </select>
        </div>

        <div className="flex-1 min-h-24 overflow-y-auto p-4 space-y-2">
          {cart.length === 0 ? (
            <div className="h-full flex flex-col items-center justify-center text-center space-y-3">
              <div className="w-14 h-14 rounded-3xl bg-page border border-line flex items-center justify-center text-gray-300 dark:text-gray-600">
                <ShoppingCart className="w-7 h-7" />
              </div>
              <div>
                <p className="text-xs font-bold text-ink">El carrito está vacío</p>
                <p className="text-[11px] text-ink-muted mt-1 max-w-[200px] mx-auto">Haz clic en los productos para agregar al ticket</p>
              </div>
            </div>
          ) : (
            cart.map(item => {
              // A promotion by required quantity shows up only once the line reaches it.
              const offers = offersFor(productPromotions, item).filter((offer) => item.quantity >= requiredOf(offer));
              return (
              <div key={cartKey(item)} className="p-3 bg-gray-50 dark:bg-white/5 rounded-2xl flex items-center justify-between border border-line">
                <div className="space-y-0.5">
                  <h4 className="font-bold text-xs text-ink">
                    {item.name}
                    {isService(item) && <span className="ml-1.5 text-[9px] font-extrabold uppercase text-brand">Servicio</span>}
                    {isCombo(item) && <span className="ml-1.5 text-[9px] font-extrabold uppercase text-brand">Combo</span>}
                  </h4>
                  <p className="text-[10px] text-ink-soft font-mono">${money(linePrice(item))} c/u</p>
                  {offers.length > 0 && onLinePromotion && (
                    <fieldset className="pt-1 space-y-0.5">
                      <legend className="sr-only">Precio de {item.name}</legend>
                      <label className="flex items-center gap-1.5 text-[11px] font-bold text-ink-soft cursor-pointer">
                        <input
                          type="radio"
                          name={`price-${cartKey(item)}`}
                          checked={!promotedQuantity(item)}
                          onChange={() => onLinePromotion(cartKey(item), null)}
                        />
                        Precio normal ${money(item.price)}
                      </label>
                      {offers.map((offer) => (
                        <label key={offer.id} className="flex items-center gap-1.5 text-[11px] font-extrabold text-brand cursor-pointer">
                          <input
                            type="radio"
                            name={`price-${cartKey(item)}`}
                            checked={item.promotion?.id === offer.id}
                            onChange={() => onLinePromotion(cartKey(item), offer)}
                          />
                          {/* One flex item: otherwise each piece of text becomes its own narrow column. */}
                          <span>
                            {offer.name}{requiredOf(offer) > 1 ? `: ${requiredOf(offer)} por` : ''} ${money(Number(offer.promoPrice))}
                            {item.quantity % requiredOf(offer) > 0 && ` · aplica a ${item.quantity - (item.quantity % requiredOf(offer))} de ${item.quantity}`}
                            <span className="font-semibold text-ink-muted">
                              {' '}· {daysLeft(offer)} {daysLeft(offer) === 1 ? 'día' : 'días'}
                            </span>
                          </span>
                        </label>
                      ))}
                    </fieldset>
                  )}
                  {item.previousPrice !== undefined && (
                    <p className="text-[10px] font-extrabold text-amber-600 dark:text-amber-400">
                      Cambió de precio: antes ${money(item.previousPrice)}
                    </p>
                  )}
                  {shortages[cartKey(item)] && (
                    <p role="alert" className="text-[10px] font-extrabold text-red-600 dark:text-red-400">
                      {shortages[cartKey(item)].available > 0
                        ? `Solo quedan ${shortages[cartKey(item)].available} unidades: baja la cantidad`
                        : 'Se agotó: quítalo del ticket'}
                    </p>
                  )}
                </div>

                <div className="flex items-center gap-3">
                  <div className="flex items-center gap-1.5 bg-card px-2 py-1 rounded-xl border border-line">
                    <button onClick={() => onQuantity(cartKey(item), -1)} className="text-ink-soft hover:text-brand font-bold text-xs cursor-pointer">
                      <Minus className="w-3.5 h-3.5" />
                    </button>
                    <QuantityInput
                      value={item.quantity}
                      label={item.name}
                      onCommit={(typed) => onQuantity(cartKey(item), typed - item.quantity)}
                    />
                    <button onClick={() => onQuantity(cartKey(item), 1)} className="text-ink-soft hover:text-brand font-bold text-xs cursor-pointer">
                      <Plus className="w-3.5 h-3.5" />
                    </button>
                  </div>

                  <span className="text-xs font-black text-ink tabular-nums min-w-[70px] text-right">
                    ${money(lineTotal(item))}
                  </span>
                </div>
              </div>
              );
            })
          )}
        </div>

        {assistant}

        {/* Fijo al borde inferior: si la ventana es muy baja, se desplaza el ticket y el cobro sigue a la vista. */}
        <div className="shrink-0 sticky bottom-0 bg-card p-5 [@media(max-height:700px)]:p-3 border-t border-line space-y-4 [@media(max-height:700px)]:space-y-2">
          <div className="space-y-2 text-xs font-semibold text-ink-soft">
            <div className="flex justify-between">
              <span>Subtotal Neto:</span>
              <span className="font-bold text-ink tabular-nums">${money(subtotal)} COP</span>
            </div>
            {promotions.length > 0 && (
              <div className="space-y-1.5" role="group" aria-label="Promociones">
                <span className="block text-[10px] font-extrabold uppercase tracking-wider text-ink-muted">Promociones</span>
                <div className="flex flex-wrap gap-1.5">
                  {promotions.map((p) => {
                    const selected = p.id === selectedPromotionId;
                    // A promotion that would take the whole ticket is not offered (the server refuses it too).
                    const fits = Number(p.amount) < subtotal
                      && !(isVoucher(p) && voucherBlock(p, subtotal, voucherContext));
                    return (
                      <button
                        key={p.id}
                        type="button"
                        aria-pressed={selected}
                        disabled={!fits}
                        onClick={() => onPromotion(p.id)}
                        className={`px-2.5 py-1 rounded-full text-[11px] font-bold border transition-colors ${
                          selected
                            ? 'bg-brand text-white border-transparent cursor-pointer'
                            : fits
                              ? 'border-line text-ink-soft hover:border-brand hover:text-brand cursor-pointer'
                              : 'border-line text-ink-muted opacity-50 cursor-not-allowed'
                        }`}
                      >
                        {p.name} −${money(Number(p.amount))}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}
            {notice && (
              <p role="status" className={`rounded-xl px-3 py-2 text-xs font-extrabold ${notice.ok ? 'bg-brand/10 text-brand' : 'border border-line text-ink-muted'}`}>
                {selectedVoucher ? 'Bono aplicado' : notice.message}
              </p>
            )}
            {promotionDiscount > 0 && (
              <div className="flex justify-between text-brand">
                <span>{selectedVoucher ? 'Bono:' : 'Promoción:'}</span>
                <span className="font-bold tabular-nums">−${money(promotionDiscount)} COP</span>
              </div>
            )}
            <div className="flex justify-between text-base font-black text-ink pt-2 border-t border-line">
              <span>Total a Cobrar:</span>
              <span className="text-xl text-brand tabular-nums">${money(total)} COP</span>
            </div>
          </div>

          {confirmation ?? (
            <button
              disabled={cart.length === 0 || hasShortage}
              onClick={onCheckout}
              className={`w-full py-3.5 rounded-2xl font-black text-sm flex items-center justify-center gap-2 shadow-lg transition-all ${
                cart.length === 0 || hasShortage
                  ? 'bg-gray-200 dark:bg-gray-800 text-ink-muted cursor-not-allowed'
                  : 'bg-solid hover:bg-solid-hover text-solid-ink shadow-[#0A0A0A]/10 active:scale-98 cursor-pointer'
              }`}
            >
              <Banknote className="w-5 h-5" />
              <span>COBRAR [F4]</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
