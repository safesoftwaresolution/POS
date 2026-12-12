import React, { useRef, useState } from 'react';
import { Button, Input, Modal } from '../ui';
import { updateMinStockApi } from '../../services/productsApi';

const FORM_ID = 'min-stock-form';
// Entero de 0 o más; el tope evita números que no caben en la columna (int).
const VALID = /^\d{1,9}$/;

/**
 * Edita el stock mínimo de un producto: con el stock igual o por debajo, el inventario lo marca para reabastecer.
 * No mueve stock. `onDone` recibe el producto actualizado que devuelve el servidor.
 */
export default function MinStockModal({ product, onClose, onDone }) {
  const [value, setValue] = useState(String(product.minStock ?? 0));
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const submittingRef = useRef(false);

  const trimmed = value.trim();
  const valid = VALID.test(trimmed);
  const canSubmit = valid && !submitting;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submittingRef.current || !canSubmit) return;
    submittingRef.current = true;
    setSubmitting(true);
    setError('');
    try {
      const updated = await updateMinStockApi(product.id, Number(trimmed));
      onDone?.(updated);
      onClose();
    } catch (err) {
      setError(err.message || 'No se pudo guardar el stock mínimo.');
      submittingRef.current = false;
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title="Stock mínimo"
      subtitle={product.name}
      size="sm"
      onClose={submitting ? undefined : onClose}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={submitting}>Cancelar</Button>
          <Button type="submit" form={FORM_ID} loading={submitting} disabled={!canSubmit}>Guardar</Button>
        </>
      )}
    >
      <form id={FORM_ID} onSubmit={handleSubmit} className="space-y-3">
        <Input
          label="Unidades mínimas"
          type="number"
          inputMode="numeric"
          min="0"
          step="1"
          autoFocus
          value={value}
          onChange={(e) => setValue(e.target.value)}
          error={trimmed !== '' && !valid ? 'Escribe un número entero de 0 o más.' : error}
          hint={`Stock actual: ${product.quantityAvailable ?? 0}. Con el stock igual o por debajo se marca para reabastecer.`}
        />
      </form>
    </Modal>
  );
}
