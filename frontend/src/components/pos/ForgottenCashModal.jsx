import React from 'react';
import { Button, Modal } from '../ui';
import { formatDateTime } from '../../utils/format';

/** Recordatorio de una caja que quedó abierta de un día anterior. No bloquea la venta. */
export default function ForgottenCashModal({ session, onCloseCash, onDismiss }) {
  return (
    <Modal
      title="No has cerrado la caja"
      subtitle={`Abierta desde ${formatDateTime(session.openedAt)}`}
      size="sm"
      onClose={onDismiss}
      footer={(
        <>
          <Button variant="soft" onClick={onDismiss}>Seguir vendiendo</Button>
          <Button onClick={onCloseCash}>Cerrar caja</Button>
        </>
      )}
    >
      <p className="text-sm font-medium text-ink-soft">
        Ciérrala antes de vender para no mezclar las ventas de hoy con las de ese día.
      </p>
    </Modal>
  );
}
