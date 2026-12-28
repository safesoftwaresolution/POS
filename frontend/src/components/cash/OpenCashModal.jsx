import React, { useState } from 'react';
import { Button, Field, Modal, MoneyInput } from '../ui';
import { openCashSessionApi } from '../../services/cashRegisterApi';

/** Abre la caja del usuario con el efectivo que ya hay en el cajón (puede ser 0). `onSkip` ofrece vender sin caja. */
export default function OpenCashModal({ onClose, onOpened, onSkip }) {
  const [openingFloat, setOpeningFloat] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e) => {
    e.preventDefault();
    setSaving(true);
    setError('');
    try {
      onOpened(await openCashSessionApi(Number(openingFloat) || 0));
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      title="Abrir mi caja"
      subtitle="Cuenta el efectivo que hay en el cajón antes de empezar a vender"
      onClose={onClose}
      dismissible={false}
      footer={(
        <>
          <Button variant="soft" onClick={onClose} disabled={saving}>Cancelar</Button>
          {onSkip && <Button variant="outline" onClick={onSkip} disabled={saving}>Vender sin caja</Button>}
          <Button type="submit" form="open-cash-form" loading={saving}>Abrir caja</Button>
        </>
      )}
    >
      <form id="open-cash-form" onSubmit={submit} className="space-y-4">
        <Field label="Fondo inicial">
          <MoneyInput autoFocus value={openingFloat} onChange={setOpeningFloat} placeholder="0" />
        </Field>
        {error && <p role="alert" className="text-[11px] font-semibold text-red-500">{error}</p>}
      </form>
    </Modal>
  );
}
