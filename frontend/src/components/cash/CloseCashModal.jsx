import React, { useState } from 'react';
import { Badge, Button, Field, Input, Modal, MoneyInput } from '../ui';
import { closeCashSessionApi, forceCloseCashSessionApi } from '../../services/cashRegisterApi';
import { closeNeedsNote, describeDifference } from '../../utils/cashSession';
import { money } from '../../utils/format';

/**
 * Cierra una caja contando el efectivo. Con `force` un administrador cierra la que otro dejó abierta: ahí la nota
 * es siempre obligatoria. Con diferencia, el servidor también exige la nota.
 */
export default function CloseCashModal({ session, force = false, onClose, onClosed }) {
  const [counted, setCounted] = useState('');
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const expected = Number(session.expectedCash || 0);
  const difference = counted === '' ? null : Number(counted) - expected;
  const summary = describeDifference(difference, money);
  const missingNote = (force && !note.trim()) || closeNeedsNote(difference, note);

  const submit = async (e) => {
    e.preventDefault();
    if (counted === '' || missingNote) return;
    setSaving(true);
    setError('');
    try {
      const body = { countedCash: Number(counted), note: note.trim() };
      onClosed(await (force ? forceCloseCashSessionApi : closeCashSessionApi)(session.id, body));
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      title={force ? `Cerrar la caja de ${session.username}` : 'Cerrar mi caja'}
      subtitle={`Efectivo esperado: ${money(expected)}`}
      onClose={onClose}
      dismissible={false}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={saving}>Cancelar</Button>
          <Button type="submit" form="close-cash-form" disabled={counted === '' || missingNote} loading={saving}>Cerrar caja</Button>
        </>
      )}
    >
      <form id="close-cash-form" onSubmit={submit} className="space-y-4">
        <Field label="Efectivo contado">
          <MoneyInput autoFocus value={counted} onChange={setCounted} placeholder="Total contado en el cajón" />
        </Field>
        {summary && <Badge tone={summary.tone}>{summary.text}</Badge>}
        <Input
          label={force || (difference !== null && difference !== 0) ? 'Nota (obligatoria)' : 'Nota (opcional)'}
          value={note}
          maxLength={500}
          onChange={(e) => setNote(e.target.value)}
          placeholder={force ? 'Por qué se cierra en su nombre' : 'Explica la diferencia'}
        />
        {error && <p role="alert" className="text-[11px] font-semibold text-red-500">{error}</p>}
      </form>
    </Modal>
  );
}
