const EXTENSIONS = {
  'application/pdf': '.pdf',
  'image/jpeg': '.jpg',
  'image/png': '.png',
  'image/webp': '.webp',
  'image/gif': '.gif',
};

// Nombre con el que se guarda un documento KYC descargado: la extensión sale del tipo que respondió el backend.
export default function storeDocumentFilename(document, blobType) {
  return `${document.documentType.toLowerCase()}-${document.id}${EXTENSIONS[blobType] || ''}`;
}
