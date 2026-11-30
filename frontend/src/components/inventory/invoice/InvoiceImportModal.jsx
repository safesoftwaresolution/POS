import React, { useRef, useState } from 'react';
import { Modal, Button, Input, Select } from '../../ui';
import InvoiceLineCard from './InvoiceLineCard';
import {
  readInvoiceApi, matchInvoiceApi, confirmInvoiceApi, savePurchaseImportSettingsApi,
} from '../../../services/purchaseImportsApi';
import useMissingProducts from './useMissingProducts';
import { getCategoriesApi } from '../../../services/categoriesApi';
import { newIdempotencyKey } from '../../../services/http';
import { prepareInvoicePhoto } from '../../../utils/image';
import {
  buildRows, applyMatch, suggestedInvoiceDiscount, reviewProblem, buildCommand,
} from '../../../utils/invoiceImport';
import useLoad from '../../../hooks/useLoad';
import asList from '../../../utils/asList';
import { money } from '../../../utils/format';

const MAX_PHOTOS = 4;

/**
 * Ingreso de mercancía desde las fotos de una factura: leer, revisar y confirmar. Nada se guarda hasta confirmar,
 * y se confirma con los mismos archivos que se leyeron.
 */
export default function InvoiceImportModal({ suppliers, products, costIncludesTax, onCostRuleChange, onClose, onDone }) {
  const { data: categories } = useLoad(() => asList(getCategoriesApi()), [], { initial: [] });
  const [photos, setPhotos] = useState([]);
  const [draft, setDraft] = useState(null);
  const [header, setHeader] = useState(null);
  const [rows, setRows] = useState([]);
  const [duplicateId, setDuplicateId] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const keyRef = useRef({ signature: '', key: '' });
  const matchRequestRef = useRef(0);
  // La lista de Inventario puede no traer todos los productos: los sugeridos que falten se piden uno a uno.
  const fetchedProducts = useMissingProducts(rows, products);

  const run = async (task, fallback) => {
    setBusy(true);
    setError('');
    try {
      await task();
    } catch (err) {
      setError(err.message || fallback);
    } finally {
      setBusy(false);
    }
  };

  const match = async (lines, supplierId, source, invoiceNumber) => {
    // Una respuesta vieja (de un proveedor ya cambiado) no pisa la actual.
    const requestId = ++matchRequestRef.current;
    const result = await matchInvoiceApi({
      supplierId: supplierId ? Number(supplierId) : null,
      supplierName: source.supplierName,
      supplierTaxId: source.supplierTaxId,
      invoiceNumber,
      descriptions: lines.map((row) => row.description),
    });
    if (requestId !== matchRequestRef.current) return;
    setRows((current) => applyMatch(current, result));
    setDuplicateId(result.duplicatePurchaseId ?? null);
    if (!supplierId && result.supplierId) {
      // Con el proveedor ya identificado, se piden sus equivalencias y facturas repetidas.
      setHeader((current) => ({ ...current, supplierId: String(result.supplierId) }));
      await match(lines, result.supplierId, source, invoiceNumber);
    }
  };

  const choosePhotos = (event) => {
    const files = Array.from(event.target.files || []);
    event.target.value = '';
    if (files.length === 0) return;
    if (photos.length + files.length > MAX_PHOTOS) {
      setError(`Una factura admite hasta ${MAX_PHOTOS} fotos.`);
      return;
    }
    run(async () => {
      const prepared = await Promise.all(files.map(prepareInvoicePhoto));
      setPhotos((current) => [...current, ...prepared]);
    }, 'No se pudo preparar la foto.');
  };

  const read = () => run(async () => {
    const result = await readInvoiceApi(photos);
    const initialRows = buildRows(result);
    setDraft(result);
    setRows(initialRows);
    setHeader({
      supplierId: '',
      invoiceNumber: result.invoiceNumber || '',
      amountsIncludeTax: result.pricesIncludeTax ?? null,
      invoiceDiscount: suggestedInvoiceDiscount(result),
      readDiscount: result.discount || null,
    });
    await match(initialRows, null, result, result.invoiceNumber);
  }, 'No se pudo leer la factura.');

  const rematch = (supplierId, invoiceNumber) => run(
    () => match(rows, supplierId, draft, invoiceNumber),
    'No se pudieron actualizar las sugerencias.',
  );

  const changeCostRule = (value) => run(async () => {
    await savePurchaseImportSettingsApi(value);
    onCostRuleChange();
  }, 'No se pudo cambiar la regla de costo.');

  const fullHeader = header && { ...header, costIncludesTax };
  const findProduct = (id) => products.find((p) => p.id === id) || fetchedProducts[id] || null;
  const productFor = (row) => (row.productId ? row.picked || findProduct(row.productId) : null);
  // Solo se confirma lo que se está viendo: cada línea debe poder mostrar su producto.
  const isVisible = (id) => Boolean(findProduct(id) || rows.some((row) => row.picked?.id === id));
  const problem = fullHeader ? reviewProblem(fullHeader, rows, isVisible) : null;

  const confirm = () => run(async () => {
    const command = buildCommand(draft.readingToken, fullHeader, rows);
    // La misma factura revisada reutiliza la clave: un reintento no duplica la compra.
    const signature = JSON.stringify(command);
    if (keyRef.current.signature !== signature) {
      keyRef.current = { signature, key: newIdempotencyKey() };
    }
    await confirmInvoiceApi(command, photos, keyRef.current.key);
    onDone();
    onClose();
  }, 'No se pudo registrar la compra.');

  const restart = () => {
    matchRequestRef.current += 1;
    setDraft(null);
    setHeader(null);
    setRows([]);
    setPhotos([]);
    setDuplicateId(null);
    setError('');
  };

  const documentAlerts = draft?.alerts.filter((a) => a.line === null) || [];

  return (
    <Modal
      title="Ingresar factura con foto"
      subtitle={draft ? 'Revisa cada línea contra la factura antes de confirmar' : 'La foto se lee con inteligencia artificial'}
      size="xl"
      onClose={onClose}
      dismissible={false}
      footer={draft ? (
        <>
          <Button variant="ghost" onClick={restart} disabled={busy}>Cambiar fotos</Button>
          <Button onClick={confirm} loading={busy} disabled={Boolean(problem) || Boolean(duplicateId)}>
            Confirmar e ingresar al inventario
          </Button>
        </>
      ) : (
        <Button onClick={read} loading={busy} disabled={photos.length === 0}>Leer factura</Button>
      )}
    >
      {error && <p role="alert" className="text-xs font-bold text-red-500">{error}</p>}

      {!draft && (
        <div className="space-y-3">
          <input type="file" accept="image/*" multiple onChange={choosePhotos} disabled={busy} aria-label="Fotos de la factura" className="text-xs text-ink" />
          <p className="text-[11px] text-ink-muted">
            Hasta {MAX_PHOTOS} fotos de la misma factura, de arriba hacia abajo. La imagen se envía a un proveedor de IA
            para leerla y, si confirmas la compra, se guarda como respaldo.
          </p>
          <ul className="space-y-1">
            {photos.map((photo, index) => (
              <li key={`${photo.name}-${index}`} className="flex items-center justify-between text-xs font-semibold text-ink">
                <span>Foto {index + 1}</span>
                <Button variant="ghost" size="sm" onClick={() => setPhotos(photos.filter((_, i) => i !== index))}>Quitar</Button>
              </li>
            ))}
          </ul>
        </div>
      )}

      {draft && header && (
        <div className="space-y-4">
          {documentAlerts.map((alert) => (
            <p key={alert.field + alert.message} className="text-[11px] font-semibold text-amber-700 dark:text-amber-400">{alert.message}</p>
          ))}
          {duplicateId && (
            <p role="alert" className="text-xs font-bold text-red-500">Esta factura ya está registrada para el proveedor.</p>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Select
              label="Proveedor"
              hint={draft.supplierName ? `En la factura: ${draft.supplierName}` : undefined}
              value={header.supplierId}
              disabled={busy}
              onChange={(e) => {
                setHeader({ ...header, supplierId: e.target.value });
                setDuplicateId(null);
                if (e.target.value) rematch(e.target.value, header.invoiceNumber);
              }}
            >
              <option value="">Elige el proveedor</option>
              {suppliers.filter((s) => s.active !== false).map((s) => <option key={s.id} value={s.id}>{s.companyName}</option>)}
            </Select>
            <Input
              label="Número de factura"
              value={header.invoiceNumber}
              maxLength={50}
              onChange={(e) => { setHeader({ ...header, invoiceNumber: e.target.value }); setDuplicateId(null); }}
              onBlur={() => header.supplierId && rematch(header.supplierId, header.invoiceNumber)}
            />
            <Select
              label="Los valores de la factura"
              value={header.amountsIncludeTax === null ? '' : String(header.amountsIncludeTax)}
              onChange={(e) => setHeader({ ...header, amountsIncludeTax: e.target.value === '' ? null : e.target.value === 'true' })}
            >
              <option value="">Elige una opción</option>
              <option value="true">Ya incluyen IVA</option>
              <option value="false">No incluyen IVA</option>
            </Select>
            <Select
              label="Costo que guarda tu tienda"
              hint="Se aplica a las compras nuevas; los descuentos siempre se restan."
              value={String(costIncludesTax)}
              disabled={busy}
              onChange={(e) => changeCostRule(e.target.value === 'true')}
            >
              <option value="true">Con IVA</option>
              <option value="false">Sin IVA</option>
            </Select>
            <Input
              label="Descuento general por restar"
              type="number"
              min="0"
              step="any"
              hint={draft.discount ? `La factura muestra ${money(draft.discount)}. Escribe cuánto falta restar (0 si las líneas ya lo restan).` : undefined}
              value={header.invoiceDiscount}
              onChange={(e) => setHeader({ ...header, invoiceDiscount: e.target.value })}
            />
            {draft.total !== null && (
              <p className="self-end text-xs font-extrabold text-ink">Total en la factura: {money(draft.total)}</p>
            )}
          </div>

          {rows.map((row, index) => (
            <InvoiceLineCard
              // Las filas no se reordenan ni se eliminan: el índice es estable.
              key={index}
              index={index}
              row={row}
              product={productFor(row)}
              categories={categories}
              alerts={draft.alerts.filter((a) => a.line === index)}
              onChange={(next) => setRows((current) => current.map((r, i) => (i === index ? next : r)))}
            />
          ))}

          {problem && <p className="text-[11px] font-bold text-ink-soft">{problem}</p>}
        </div>
      )}
    </Modal>
  );
}
