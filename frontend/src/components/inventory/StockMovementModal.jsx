import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AlertTriangle } from 'lucide-react';
import { Button, Field, Input, Modal, SegmentedControl, Select, inputClass } from '../ui';
import ProductPicker from './ProductPicker';
import { createInventoryMovementApi, createPurchaseApi } from '../../services/inventoryApi';
import { newIdempotencyKey } from '../../services/http';
import { getProductPresentationsApi } from '../../services/productsApi';
import { money } from '../../utils/format';
import { formatExpiryDate } from '../../utils/expiry';
import { OPERATIONS, noteMaxLength, planMovement, planPurchase, reasonsFor } from './movementReasons';

const FORM_ID = 'stock-movement-form';
const ERROR_BOX = 'p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold';
const WARNING_BOX = 'p-3 bg-amber-50 dark:bg-amber-500/10 text-amber-700 dark:text-amber-400 border border-amber-200 dark:border-amber-500/30 rounded-xl text-xs font-bold flex items-start gap-2';

const SUBMIT_LABELS = {
  PURCHASE: 'Registrar compra',
  ENTRY: 'Registrar entrada',
  EXIT: 'Registrar salida',
  COUNT: 'Ajustar inventario',
};

const HELP = {
  PURCHASE: 'La mercancía llega de un proveedor. Cuenta en el reporte de compras.',
  ENTRY: 'Sube el stock sin proveedor: inventario inicial, mercancía que ya tenías o una bonificación.',
  EXIT: 'Baja el stock: vencimiento, daño, pérdida, consumo propio o devolución a un proveedor.',
  COUNT: 'Escribe lo que contaste en el estante y el sistema ajusta la diferencia.',
};

const onlyDigits = (value) => value.replace(/\D/g, '').slice(0, 7);
const signed = (n) => `${n > 0 ? '+' : ''}${n.toLocaleString('es-CO')}`;

/**
 * Modal "Mover stock": compra a proveedor, entrada y salida sin proveedor, y conteo físico de un producto.
 * `product` (opcional) llega preseleccionado desde la fila de la tabla; `onDone` se llama tras registrar.
 */
export default function StockMovementModal({ product: initialProduct = null, suppliers = [], onClose, onDone, onGoToSuppliers }) {
  // El producto vive en el estado: es la foto del stock al abrir o elegir. La lista de Inventario se refresca sola
  // cada 15 s y no debe mover el "Sistema: X" del conteo mientras se escribe. El movimiento es relativo (suma o
  // resta la diferencia), así que una venta posterior se descuenta del conteo en vez de pisarse.
  const [product, setProduct] = useState(initialProduct);
  const [operation, setOperation] = useState(suppliers.length > 0 ? 'PURCHASE' : 'ENTRY');
  const [supplierId, setSupplierId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [counted, setCounted] = useState('');
  const [reasonCode, setReasonCode] = useState('');
  const [note, setNote] = useState('');
  // Vencimiento de la mercancía que llega (solo Compra y Entrada): guarda un lote con estas unidades.
  const [expirationDate, setExpirationDate] = useState('');
  const [lotCode, setLotCode] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  // Candado síncrono: el estado `submitting` llega al siguiente render; este evita un segundo envío en el mismo tick.
  const submittingRef = useRef(false);
  // Clave de idempotencia de la compra: se reutiliza si se reintenta lo mismo y cambia si cambia la compra.
  const purchaseKeyRef = useRef({ signature: '', key: '' });

  // Presentaciones activas del producto (solo en Compra): se compra por paquete y el stock sube en unidades sueltas.
  const [presentationsOf, setPresentationsOf] = useState({ productId: null, list: [] });
  const [presentationId, setPresentationId] = useState('');
  useEffect(() => {
    if (!product?.id) return undefined;
    let alive = true;
    getProductPresentationsApi(product.id)
      .then((list) => { if (alive) setPresentationsOf({ productId: product.id, list: list.filter((p) => p.active) }); })
      .catch(() => { if (alive) setPresentationsOf({ productId: product.id, list: [] }); });
    return () => { alive = false; };
  }, [product?.id]);
  const presentations = presentationsOf.productId === product?.id ? presentationsOf.list : [];
  const presentation = operation === 'PURCHASE'
    ? presentations.find((p) => String(p.id) === presentationId) ?? null
    : null;
  const factor = presentation?.unitsPerPresentation ?? 1;

  const currentStock = product?.quantityAvailable ?? 0;
  const baseCost = Number(product?.purchasePrice) || 0;
  // Con paquete, el costo que se envía es el de UN paquete; el costo del producto sigue siendo por unidad suelta.
  const unitCost = Math.round(baseCost * factor * 100) / 100;
  const reasons = reasonsFor(operation);
  const reason = reasons?.find((r) => r.code === reasonCode) ?? null;

  const plan = useMemo(
    () => (operation === 'PURCHASE'
      ? planPurchase({ supplierId, quantity })
      : planMovement({ operation, quantity, counted, reasonCode, note, currentStock })),
    [operation, supplierId, quantity, counted, reasonCode, note, currentStock]
  );

  const typed = operation === 'COUNT' ? counted !== '' : quantity !== '';
  const canSubmit = Boolean(product) && plan.ok && !submitting;

  const changeOperation = (id) => {
    if (id === operation) return;
    setOperation(id);
    setPresentationId('');
    setReasonCode('');
    setNote('');
    setExpirationDate('');
    setLotCode('');
    setError('');
  };

  const changeProduct = (next) => {
    setProduct(next);
    setPresentationId('');
    setCounted('');
    setExpirationDate('');
    setLotCode('');
    setError('');
  };

  const bringsGoods = operation === 'PURCHASE' || operation === 'ENTRY';
  const lot = bringsGoods && expirationDate ? { expirationDate, lotCode: lotCode.trim() } : {};

  const purchaseKey = (signature) => {
    if (purchaseKeyRef.current.signature !== signature) {
      purchaseKeyRef.current = { signature, key: newIdempotencyKey() };
    }
    return purchaseKeyRef.current.key;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submittingRef.current || !canSubmit) return;
    submittingRef.current = true;
    setSubmitting(true);
    setError('');
    try {
      if (operation === 'PURCHASE') {
        await createPurchaseApi(
          {
            supplierId: Number(supplierId),
            items: [{
              productId: product.id, quantity: plan.quantity, unitCost,
              presentationId: presentation?.id ?? null,
              expirationDate: lot.expirationDate || null, lotCode: lot.lotCode || null,
            }],
          },
          // La fecha y el lote forman parte de la compra: si cambian, es otra compra y necesita otra clave.
          purchaseKey(`${product.id}|${supplierId}|${plan.quantity}|${unitCost}|${presentation?.id ?? ''}|${lot.expirationDate || ''}|${lot.lotCode || ''}`)
        );
      } else {
        await createInventoryMovementApi(product.id, plan.movementType, plan.quantity, plan.reason, lot);
      }
    } catch (err) {
      setError(err.message || 'No se pudo registrar el movimiento.');
      submittingRef.current = false;
      setSubmitting(false);
      return;
    }
    // Ya quedó registrado: cerrar y refrescar, sin volver a habilitar el botón.
    onClose();
    onDone?.();
  };

  return (
    <Modal
      title="Mover stock"
      subtitle="Registra lo que entra o sale de tu inventario"
      onClose={onClose}
      dismissible={false}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={submitting}>Cancelar</Button>
          <Button type="submit" form={FORM_ID} loading={submitting} disabled={!canSubmit}>{SUBMIT_LABELS[operation]}</Button>
        </>
      )}
    >
      <form id={FORM_ID} onSubmit={handleSubmit} className="space-y-4">
        <div className="space-y-1.5">
          <span className="block text-[11px] font-bold uppercase tracking-wider text-ink-soft">Producto</span>
          <ProductPicker value={product} onChange={changeProduct} />
        </div>

        <SegmentedControl options={OPERATIONS} value={operation} onChange={changeOperation} ariaLabel="Operación" />
        <p className="text-[11px] text-ink-muted -mt-2">{HELP[operation]}</p>

        {operation === 'PURCHASE' && (
          <>
            {suppliers.length === 0 && (
              <div className={WARNING_BOX}>
                <AlertTriangle className="w-4 h-4 shrink-0" />
                <span>
                  Aún no tienes proveedores registrados.{' '}
                  <button type="button" onClick={onGoToSuppliers} className="underline font-bold cursor-pointer">Crea uno aquí</button>
                  {' '}antes de registrar una compra, o usa Entrada para cargar stock sin proveedor.
                </span>
              </div>
            )}
            <Select
              label="Proveedor"
              value={supplierId}
              onChange={(e) => setSupplierId(e.target.value)}
              disabled={suppliers.length === 0}
            >
              <option value="" disabled>Selecciona un proveedor...</option>
              {suppliers.map((s) => <option key={s.id} value={s.id}>{s.companyName}</option>)}
            </Select>
          </>
        )}

        {operation === 'COUNT' ? (
          <>
            <Input
              label="Cantidad contada"
              inputMode="numeric"
              value={counted}
              onChange={(e) => setCounted(onlyDigits(e.target.value))}
              placeholder="Lo que hay en el estante"
              disabled={!product}
            />
            {product && plan.diff !== undefined && (
              <div className="p-3 bg-page border border-line rounded-xl text-xs font-semibold text-ink-soft space-y-1">
                <p>
                  Sistema: <span className="font-black text-ink tabular-nums">{currentStock.toLocaleString('es-CO')}</span>
                  {' → '}Contado: <span className="font-black text-ink tabular-nums">{Number(counted).toLocaleString('es-CO')}</span>
                  {' '}(diferencia <span className="font-black text-ink tabular-nums">{signed(plan.diff)}</span>)
                </p>
                <p className="text-[11px] text-ink-muted">Si se vende algo mientras tanto, esa venta se descuenta del conteo.</p>
              </div>
            )}
            <Input
              label="Nota (opcional)"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              maxLength={150}
              placeholder="Ej. Conteo de fin de mes"
            />
          </>
        ) : (
          <>
            {operation === 'PURCHASE' && presentations.length > 0 && (
              <Select label="Comprar por" value={presentationId} onChange={(e) => setPresentationId(e.target.value)}>
                <option value="">Unidad suelta</option>
                {presentations.map((p) => (
                  <option key={p.id} value={p.id}>{p.name} ({p.unitsPerPresentation} uds)</option>
                ))}
              </Select>
            )}
            <Input
              label={operation === 'PURCHASE' ? (presentation ? `Cantidad de ${presentation.name}` : 'Cantidad comprada') : 'Cantidad'}
              inputMode="numeric"
              value={quantity}
              onChange={(e) => setQuantity(onlyDigits(e.target.value))}
              placeholder="Ej. 10, 25, 50..."
              disabled={!product}
            />
            {bringsGoods && (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <Field label="Vencimiento de lo que llega (opcional)">
                    <input
                      type="date"
                      className={inputClass}
                      value={expirationDate}
                      onChange={(e) => setExpirationDate(e.target.value)}
                      disabled={!product}
                    />
                  </Field>
                  <Input
                    label="Lote (opcional)"
                    className="font-mono"
                    value={lotCode}
                    onChange={(e) => setLotCode(e.target.value)}
                    maxLength={50}
                    placeholder="Ej. L-2210"
                    disabled={!product || !expirationDate}
                  />
                </div>
                {product?.expirationDate && !expirationDate && (
                  <div className={WARNING_BOX}>
                    <AlertTriangle className="w-4 h-4 shrink-0" />
                    <span>
                      Este producto ya maneja vencimiento (próximo: {formatExpiryDate(product.expirationDate)}). Indica la fecha de esta
                      mercancía para no perder el control; si no la pones, estas unidades quedan sin fecha.
                    </span>
                  </div>
                )}
              </>
            )}
            {reasons && (
              <>
                <Select label="Motivo" value={reasonCode} onChange={(e) => setReasonCode(e.target.value)} disabled={!product}>
                  <option value="" disabled>Elige un motivo...</option>
                  {reasons.map((r) => <option key={r.code} value={r.code}>{r.label}</option>)}
                </Select>
                <Input
                  label={reason?.requiresNote ? 'Nota' : 'Nota (opcional)'}
                  value={note}
                  onChange={(e) => setNote(e.target.value)}
                  maxLength={reason ? noteMaxLength(reason) : 200}
                  placeholder={reason?.requiresNote ? 'Cuéntanos qué pasó' : 'Detalle adicional'}
                />
              </>
            )}
            {operation === 'PURCHASE' && product && (
              <p className="text-[11px] text-ink-muted">
                {unitCost > 0
                  ? <>Costo {presentation ? 'del paquete' : 'unitario'}: <span className="font-bold text-ink-soft">{money(unitCost)}</span> (el costo actual del producto{presentation ? ` × ${factor}` : ''}).</>
                  : 'Este producto no tiene costo de compra registrado: la compra se guarda con costo $0.'}
              </p>
            )}
            {product && plan.ok && (
              <p className="text-[11px] font-semibold text-ink-soft">
                Stock: {currentStock.toLocaleString('es-CO')} →{' '}
                <span className="font-black text-ink tabular-nums">
                  {(operation === 'EXIT' ? currentStock - plan.quantity : currentStock + plan.quantity * factor).toLocaleString('es-CO')}
                </span>
                {presentation && <span className="text-ink-muted"> ({plan.quantity} × {factor} = {(plan.quantity * factor).toLocaleString('es-CO')} uds)</span>}
              </p>
            )}
          </>
        )}

        {product && typed && !plan.ok && (
          <p className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">{plan.error}</p>
        )}
        {error && <div className={ERROR_BOX}>{error}</div>}
      </form>
    </Modal>
  );
}
