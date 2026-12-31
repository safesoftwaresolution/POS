import React, { useState } from 'react';
import { Button, Input, Modal } from '../ui';

/** Pide un nombre (opcional) antes de guardar la venta para cobrarla despuÃ©s. */
export default function HoldTicketModal({ initialName = '', onClose, onSave }) {
  const [name, setName] = useState(initialName);
  const submit = (e) => {
    e.preventDefault();
    onSave(name.trim());
  };
  return (
    <Modal
      title="Guardar venta"
      size="sm"
      onClose={onClose}
      footer={(
        <>
          <Button variant="outline" onClick={onClose}>Cancelar</Button>
          <Button type="submit" form="hold-ticket-form">Guardar venta</Button>
        </>
      )}
    >
      <form id="hold-ticket-form" onSubmit={submit}>
        <Input label="Nombre (opcional)" placeholder="Mesa 3, Don Carlos…" maxLength={30} autoFocus value={name} onChange={(e) => setName(e.target.value)} />
      </form>
    </Modal>
  );
}
