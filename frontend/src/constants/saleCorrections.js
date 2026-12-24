export const CORRECTION_TYPES = [
  { id: 'PAYMENT_METHOD', label: 'Cambiar método de pago' },
  { id: 'CUSTOMER', label: 'Cambiar el cliente' },
  { id: 'ITEMS', label: 'Corregir los productos' },
  { id: 'VOID', label: 'Eliminar la venta' },
];

export const CORRECTION_STATUS = {
  PENDING: { label: 'Pendiente', tone: 'warning' },
  APPROVED: { label: 'Aprobada', tone: 'success' },
  REJECTED: { label: 'Rechazada', tone: 'danger' },
};

export const correctionLabel = (type) => CORRECTION_TYPES.find((t) => t.id === type)?.label || type;
