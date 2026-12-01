import React, { useRef, useState } from 'react';
import { Camera } from 'lucide-react';
import { Modal, Button, Input, Select } from '../../ui';
import InvoiceLineCard from './InvoiceLineCard';
import {
  readInvoiceApi, matchInvoiceApi, confirmInvoiceApi, savePurchaseImportSettingsApi, previewInvoiceCostsApi,
} from '../../../services/purchaseImportsApi';
import useMissingProducts from './useMissingProducts';
import { getCategoriesApi } from '../../../services/categoriesApi';
import { newIdempotencyKey } from '../../../services/http';
import { prepareInvoicePhoto } from '../../../utils/image';
import {
  buildRows, applyMatch, suggestedInvoiceDiscount, reviewProblem, buildCommand, productForRow,
  clearSuggestions, NEW_SUPPLIER, costsRequest, salePriceOf, priceProblem,
} from '../../../utils/invoiceImport';
import useLoad from '../../../hooks/useLoad';
import useDebouncedValue from '../../../hooks/useDebouncedValue';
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
    } else if (!supplierId && source.supplierName) {
      // Ninguno coincide: se propone crearlo, y la persona revisa los datos leídos.
      setHeader((current) => (current.supplierId ? current : { ...current, supplierId: NEW_SUPPLIER }));
    }
  };

  const addPhotos = (list) => {
    const files = Array.from(list || []).filter((file) => file.type.startsWith('image/'));
    if (busy) return;
    if (files.length === 0) {
      if (list?.length) setError('Solo se pueden cargar imágenes.');
      return;
    }
    if (photos.length + files.length > MAX_PHOTOS) {
      setError(`Una factura admite hasta ${MAX_PHOTOS} fotos.`);
      return;
    }
    run(async () => {
      const prepared = await Promise.all(files.map(prepareInvoicePhoto));
      setPhotos((current) => [...current, ...prepared]);
    }, 'No se pudo preparar la foto.');
  };

  const choosePhotos = (event) => {
    addPhotos(event.target.files && Array.from(event.target.files));
    // Permite volver a elegir el mismo archivo después de quitarlo.
    event.target.value = '';
  };

  const dropPhotos = (event) => {
    event.preventDefault();
    addPhotos(Array.from(event.dataTransfer.files));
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
      newSupplier: { companyName: result.supplierName || '', taxId: result.supplierTaxId || '' },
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
  const productFor = (row) => productForRow(row, findProduct);

  // Todo lo que cambia un costo. La regla de la tienda va en la firma aunque la aplique el backend.
  const costsSignature = fullHeader
    ? JSON.stringify({ rule: costIncludesTax, request: costsRequest(fullHeader, rows) })
    : '';
  const settledSignature = useDebouncedValue(costsSignature, 400);
  const { data: preview, error: costsError } = useLoad(
    async () => {
      const result = await previewInvoiceCostsApi(JSON.parse(settledSignature).request);
      return { signature: settledSignature, unitCosts: result.unitCosts };
    },
    [settledSignature],
    { enabled: Boolean(settledSignature), errorMessage: 'No se pudieron calcular los costos.' },
  );
  // Nunca se muestra el costo de una versión anterior de la revisión.
  const costs = preview?.signature === costsSignature ? preview.unitCosts : null;

  // Solo se confirma lo que se está viendo: la misma consulta que pinta cada línea decide si está completa.
  const problem = fullHeader
    ? reviewProblem(fullHeader, rows, (row) => productFor(row) !== null) || priceProblem(rows, costs, productFor)
    : null;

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
          <label
            onDragOver={(e) => e.preventDefault()}
            onDrop={dropPhotos}
            className="flex flex-col items-center gap-2 px-4 py-8 rounded-2xl border-2 border-dashed border-line-strong hover:border-brand focus-within:border-brand bg-page cursor-pointer text-center transition-colors"
          >
            <Camera className="w-7 h-7 text-brand" />
            <span className="px-4 py-2 rounded-xl bg-brand text-white text-xs font-bold">
              {busy ? 'Procesando...' : 'Seleccionar fotos'}
            </span>
            <span className="text-[11px] font-semibold text-ink-soft">o arrástralas hasta aquí</span>
            <input type="file" accept="image/*" multiple onChange={choosePhotos} disabled={busy} aria-label="Fotos de la factura" className="sr-only" />
          </label>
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
                if (e.target.value === NEW_SUPPLIER) {
                  matchRequestRef.current += 1;
                  setRows(clearSuggestions);
                } else if (e.target.value) {
                  rematch(e.target.value, header.invoiceNumber);
                }
              }}
            >
              <option value="">Elige el proveedor</option>
              <option value={NEW_SUPPLIER}>+ Crear proveedor nuevo</option>
              {suppliers.filter((s) => s.active !== false).map((s) => <option key={s.id} value={s.id}>{s.companyName}</option>)}
            </Select>
            {header.supplierId === NEW_SUPPLIER && (
              <div className="sm:col-span-2 sm:order-last grid grid-cols-1 sm:grid-cols-2 gap-3 p-3 rounded-2xl border border-dashed border-line">
                <p className="sm:col-span-2 text-[11px] font-bold text-ink-soft">
                  Este proveedor se creará al confirmar la compra. Revisa sus datos contra la factura.
                </p>
                <Input
                  label="Nombre del proveedor"
                  maxLength={100}
                  value={header.newSupplier.companyName}
                  onChange={(e) => setHeader({ ...header, newSupplier: { ...header.newSupplier, companyName: e.target.value } })}
                />
                <Input
                  label="NIT"
                  maxLength={50}
                  value={header.newSupplier.taxId}
                  onChange={(e) => setHeader({ ...header, newSupplier: { ...header.newSupplier, taxId: e.target.value } })}
                />
              </div>
            )}
            <Input
              label="Número de factura"
              value={header.invoiceNumber}
              maxLength={50}
              onChange={(e) => { setHeader({ ...header, invoiceNumber: e.target.value }); setDuplicateId(null); }}
              onBlur={() => header.supplierId && header.supplierId !== NEW_SUPPLIER
                && rematch(header.supplierId, header.invoiceNumber)}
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
              adjustsAmounts={header.amountsIncludeTax !== costIncludesTax || Number(header.invoiceDiscount) > 0}
              cost={costs?.[index] ?? null}
              salePrice={salePriceOf(row, rows, productFor(row))}
              onChange={(next) => setRows((current) => current.map((r, i) => (i === index ? next : r)))}
            />
          ))}

          {costsError && <p role="alert" className="text-[11px] font-bold text-red-500">{costsError}</p>}
          {problem && <p className="text-[11px] font-bold text-ink-soft">{problem}</p>}
        </div>
      )}
    </Modal>
  );
}
