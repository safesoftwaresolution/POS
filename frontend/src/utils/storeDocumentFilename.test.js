import { describe, expect, it } from 'vitest';
import storeDocumentFilename from './storeDocumentFilename';

describe('storeDocumentFilename', () => {
  it('names the file after the document and the returned type', () => {
    expect(storeDocumentFilename({ id: 7, documentType: 'ID_CARD' }, 'application/pdf')).toBe('id_card-7.pdf');
    expect(storeDocumentFilename({ id: 8, documentType: 'RUT' }, 'image/jpeg')).toBe('rut-8.jpg');
  });

  it('adds no extension for an unknown type', () => {
    expect(storeDocumentFilename({ id: 9, documentType: 'OTHER' }, 'application/octet-stream')).toBe('other-9');
  });
});
