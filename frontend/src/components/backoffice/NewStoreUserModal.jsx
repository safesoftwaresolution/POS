import React, { useState } from 'react';
import { Button, Input, Modal, Select } from '../ui';
import DocumentFields from '../users/DocumentFields';
import useLoad from '../../hooks/useLoad';
import { ROLE_LABELS } from '../../constants/roles';
import { createStoreUserApi } from '../../services/backoffice/usersDirectoryApi';
import { getBackofficeStoresApi } from '../../services/backoffice/storesApi';

const STORE_ROLES = ['ADMINISTRATOR', 'SUPERVISOR', 'SELLER'];
const MIN_PASSWORD = 8;
const MAX_STORES = 500;

/** SUPER_ADMIN creating a user for one of the stores. */
export default function NewStoreUserModal({ initialStoreId = '', onClose, onSaved }) {
  const [form, setForm] = useState({
    storeId: initialStoreId, fullName: '', username: '', email: '', password: '', role: 'SELLER',
    documentType: '', documentNumber: '',
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const set = (patch) => setForm(prev => ({ ...prev, ...patch }));

  const { data: stores, error: storesError } = useLoad(
    async () => (await getBackofficeStoresApi('ALL', '', 0, MAX_STORES)).content,
    [],
    { initial: [], errorMessage: 'No se pudieron cargar los locales.' },
  );

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    if (!form.storeId) return setError('Elige el local.');
    if (!form.fullName.trim()) return setError('El nombre completo es obligatorio.');
    if (!form.username.trim()) return setError('El nombre de usuario es obligatorio.');
    if (!form.email.trim()) return setError('El correo es obligatorio.');
    if (form.password.length < MIN_PASSWORD) return setError(`La contraseña debe tener al menos ${MIN_PASSWORD} caracteres.`);
    if (!form.documentType !== !form.documentNumber) return setError('Completa el tipo y el número de documento, o deja ambos vacíos.');
    setSaving(true);
    try {
      const created = await createStoreUserApi({
        fullName: form.fullName.trim(),
        username: form.username.trim(),
        email: form.email.trim(),
        password: form.password,
        role: form.role,
        storeId: Number(form.storeId),
        documentType: form.documentType,
        documentNumber: form.documentNumber,
      });
      onSaved(created);
      onClose();
    } catch (err) {
      setError(err.message || 'No se pudo crear el usuario.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Nuevo usuario" subtitle="Cuenta con acceso a un local" onClose={onClose} dismissible={false}>
      <form onSubmit={handleSubmit} className="space-y-4" noValidate>
        <Select label="Local" value={form.storeId} onChange={e => set({ storeId: e.target.value })} required>
          <option value="">Selecciona un local...</option>
          {stores.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
        </Select>
        <Input label="Nombre completo" value={form.fullName} onChange={e => set({ fullName: e.target.value })} required />
        <DocumentFields type={form.documentType} number={form.documentNumber} onChange={set} />
        <Input label="Usuario" value={form.username} autoComplete="off"
          onChange={e => set({ username: e.target.value.replace(/\s/g, '') })} required />
        <Input label="Correo" type="email" value={form.email} onChange={e => set({ email: e.target.value })} required />
        <Input label="Contraseña" type="password" autoComplete="new-password" value={form.password}
          hint={`Mínimo ${MIN_PASSWORD} caracteres, con letras y números`} onChange={e => set({ password: e.target.value })} required />
        <Select label="Rol" value={form.role} onChange={e => set({ role: e.target.value })}>
          {STORE_ROLES.map(r => <option key={r} value={r}>{ROLE_LABELS[r]}</option>)}
        </Select>

        {(error || storesError) && <p className="text-xs font-semibold text-red-500">{error || storesError}</p>}

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="soft" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving}>Crear usuario</Button>
        </div>
      </form>
    </Modal>
  );
}
