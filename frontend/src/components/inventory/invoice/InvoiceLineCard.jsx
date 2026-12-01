import React from 'react';
import ProductPicker from '../ProductPicker';
import PackChoice from './PackChoice';
import { Badge, Button, Input, Select } from '../../ui';
import { cx } from '../../ui/cx';
import { money, moneyExact } from '../../../utils/format';

const SOURCE_LABELS = { REMEMBERED: 'Recordado de este proveedor', EXACT_NAME: 'Nombre idéntico' };

/** Una línea leída: qué producto es, cuántas unidades entran y cuánto costó. */
export default function InvoiceLineCard({
  index, row, product, categories, alerts, reason, canClose, adjustsAmounts, cost, salePrice, onChange, onClose,
}) {
  // Cualquier decisión de la persona marca la fila: una nueva sugerencia ya no la pisa.
  const decide = (patch) => onChange({ ...row, ...patch, touched: true });
  const edit = (patch) => onChange({ ...row, ...patch });
  const editNew = (patch) => onChange({ ...row, touched: true, newProduct: { ...row.newProduct, ...patch } });
  const units = Number(row.quantity) * Number(row.unitsPerPackage);

  return (
    <div className={cx('border border-line rounded-2xl p-4 space-y-3 bg-card', row.excluded && 'opacity-60')}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-xs font-extrabold text-ink min-w-0">
          {index + 1}. {row.description}
          {row.unit && <span className="ml-1 text-ink-muted font-semibold">({row.unit})</span>}
        </p>
        <label className="flex items-center gap-1.5 text-[11px] font-bold text-ink-soft cursor-pointer">
          <input type="checkbox" checked={row.excluded} onChange={(e) => edit({ excluded: e.target.checked })} />
          No ingresar
        </label>
      </div>

      {reason && <p className="text-[11px] font-bold text-ink">{reason}</p>}

      {alerts.map((alert) => (
        <p key={alert.field + alert.message} className="text-[11px] font-semibold text-amber-700 dark:text-amber-400">
          {alert.message}
        </p>
      ))}

      {!row.excluded && (
        <>
          {row.mode !== 'new' && (
            <div className="space-y-2">
              <ProductPicker
                value={product}
                activeOnly
                onChange={(next) => decide({
                  productId: next?.id ?? null, mode: next ? 'existing' : '', source: null, picked: next, newSalePrice: '',
                })}
              />
              {row.source && <Badge tone="info">{SOURCE_LABELS[row.source]}</Badge>}
              {!product && row.candidates.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="text-[11px] text-ink-muted">Parecidos:</span>
                  {row.candidates.map((candidate) => (
                    <Button
                      key={candidate.productId}
                      variant="soft"
                      size="sm"
                      onClick={() => decide({
                        productId: candidate.productId, mode: 'existing', source: null, picked: null, newSalePrice: '',
                      })}
                    >
                      {candidate.name}
                    </Button>
                  ))}
                </div>
              )}
              {!product && (
                <Button variant="outline" size="sm" onClick={() => decide({ mode: 'new', productId: null, source: null, newSalePrice: '' })}>
                  Crear producto nuevo
                </Button>
              )}
            </div>
          )}

          {row.mode === 'new' && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 p-3 rounded-2xl border border-dashed border-line">
              <Input label="Nombre" value={row.newProduct.name} maxLength={100} onChange={(e) => editNew({ name: e.target.value })} />
              <Select label="Categoría" value={row.newProduct.categoryId} onChange={(e) => editNew({ categoryId: e.target.value })}>
                <option value="">Elige una categoría</option>
                {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
              </Select>
              <details className="sm:col-span-2">
                <summary className="text-[11px] font-bold text-ink-soft cursor-pointer">Código interno y de barras (opcional)</summary>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-3">
                  <Input label="Código interno" hint="Ya viene uno propuesto." value={row.newProduct.internalCode} maxLength={50} onChange={(e) => editNew({ internalCode: e.target.value })} />
                  <Input label="Código de barras" value={row.newProduct.barcode} maxLength={50} onChange={(e) => editNew({ barcode: e.target.value })} />
                </div>
              </details>
              <div className="flex items-end">
                <Button variant="ghost" size="sm" onClick={() => decide({ mode: '' })}>Usar un producto existente</Button>
              </div>
            </div>
          )}

          {row.packSize && (
            <PackChoice
              row={row}
              // El aviso compara con el precio con el que va a quedar el producto.
              product={row.mode === 'existing' && product ? { ...product, salePrice: salePrice ?? product.salePrice } : null}
              adjustsAmounts={adjustsAmounts}
              onChoose={(units) => edit({ unitsPerPackage: units, unitsChosen: true })}
            />
          )}

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
            <Input label="Cantidad" type="number" min="1" step="any" value={row.quantity} onChange={(e) => edit({ quantity: e.target.value })} />
            <Input label="Unid. por empaque" type="number" min="1" step="1" value={row.unitsPerPackage} onChange={(e) => edit({ unitsPerPackage: e.target.value, unitsChosen: true })} />
            <Input label="Valor de la línea" type="number" min="0" step="any" value={row.amount} onChange={(e) => edit({ amount: e.target.value })} />
            <Input label="Descuento por restar" type="number" min="0" step="any" hint={row.readDiscount ? `En la factura: ${money(row.readDiscount)}` : undefined} value={row.discount} onChange={(e) => edit({ discount: e.target.value })} />
            <Input label="IVA %" type="number" min="0" max="100" step="any" value={row.taxRate} onChange={(e) => edit({ taxRate: e.target.value })} />
          </div>
          {Number.isInteger(units) && units > 0 && (
            <p className="text-[11px] font-bold text-ink-soft">Entran {units} unidades al inventario.</p>
          )}
          {cost !== null && (
            <p className="text-xs font-extrabold text-ink">Costo por unidad: {moneyExact(cost)}</p>
          )}
        </>
      )}

      {row.excluded && (
        <p className="text-[11px] font-semibold text-ink-muted">
          No entra al inventario: el total de la compra no coincidirá con el de la factura.
        </p>
      )}

      <div className="flex justify-end">
        <Button variant="outline" size="sm" disabled={!canClose} aria-label={`Marcar línea ${index + 1} como revisada`} onClick={onClose}>
          Marcar como revisada
        </Button>
      </div>
    </div>
  );
}
