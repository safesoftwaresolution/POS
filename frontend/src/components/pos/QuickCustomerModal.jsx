import React, { useState } from 'react';
import { Button, Input, Modal } from '../ui';
import { createCustomerApi } from '../../services/customersApi';

/** Alta rápida desde el ticket: lo justo para facturar a una persona. Los datos fiscales completos van en Clientes. */
export default function QuickCustomerModal({ onClose, onCreated }) {
  const [form, setForm] = useState({ fullName: '', identification: '', email: '', phone: '' });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const valid = form.fullName.trim() !== '' && form.identification.trim() !== '';
  const field = (name) => ({ value: form[name], onChange: (e) => setForm({ ...form, [name]: e.target.value }) });

  const submit = async (e) => {
    e.preventDefault();
    if (!valid || saving) return;
    setSaving(true);
    setError('');
    try {
      onCreated(await createCustomerApi({
        fullName: form.fullName.trim(),
        identification: form.identification.trim(),
        email: form.email.trim() || null,
        phone: form.phone.trim() || null,
      }));
    } catch (err) {
      setError(err?.message || 'No se pudo crear el cliente.');
      setSaving(false);
    }
  };

  return (
    <Modal title="Nuevo cliente" subtitle="Queda asignado a esta venta" onClose={onClose} dismissible={false} size="sm">
      <form onSubmit={submit} className="space-y-4">
        <Input label="Nombre completo" required autoFocus {...field('fullName')} />
        <Input label="Cédula o NIT" required inputMode="numeric" {...field('identification')} />
        <Input label="Correo (para enviarle la factura)" type="email" {...field('email')} />
        <Input label="Teléfono" type="tel" {...field('phone')} />
        {error && <p role="alert" className="text-xs font-bold text-red-600 dark:text-red-400">{error}</p>}
        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving} disabled={!valid}>Crear y asignar</Button>
        </div>
      </form>
    </Modal>
  );
}
