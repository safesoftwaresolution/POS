import React from 'react';
import { Input, Select } from '../ui';
import { DOCUMENT_TYPES } from '../../constants/documentTypes';

/** Optional identity document of a user: type and number are filled together. */
export default function DocumentFields({ type, number, onChange }) {
  return (
    <div className="grid sm:grid-cols-2 gap-4">
      <Select label="Tipo de documento" value={type} onChange={e => onChange({ documentType: e.target.value })}>
        <option value="">Sin documento</option>
        {DOCUMENT_TYPES.map(d => <option key={d.value} value={d.value}>{d.label}</option>)}
      </Select>
      <Input label="Número de documento" value={number} maxLength={20} autoComplete="off"
        onChange={e => onChange({ documentNumber: e.target.value.replace(/[^A-Za-z0-9-]/g, '') })} />
    </div>
  );
}
