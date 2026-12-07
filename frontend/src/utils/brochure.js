// Ayudas del catálogo del local: orden, dirección pública y tamaño legible. Sin lógica de negocio: el backend decide.

export const MAX_BROCHURE_FILES = 10;
export const MAX_BROCHURE_BYTES = 10 * 1024 * 1024;
export const BROCHURE_ACCEPT = 'application/pdf,image/jpeg,image/png,image/webp,image/gif';

/** Ids en el orden nuevo tras mover el archivo de `index` una posición (`delta` -1 sube, +1 baja). */
export function moveId(ids, index, delta) {
  const target = index + delta;
  if (index < 0 || index >= ids.length || target < 0 || target >= ids.length) return ids;
  const next = [...ids];
  [next[index], next[target]] = [next[target], next[index]];
  return next;
}

/** Dirección que se comparte con la gente. */
export function brochurePageUrl(origin, code) {
  return `${origin}/catalogo/${code}`;
}

export function formatFileSize(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export const isImageType = (contentType) => typeof contentType === 'string' && contentType.startsWith('image/');

/** Mensaje si el archivo no se puede subir; null si está bien. El backend vuelve a validar. */
export function brochureFileProblem(file, currentCount) {
  if (currentCount >= MAX_BROCHURE_FILES) return `Cada local puede tener hasta ${MAX_BROCHURE_FILES} archivos.`;
  if (file.size > MAX_BROCHURE_BYTES) return 'El archivo pesa más de 10 MB.';
  if (!BROCHURE_ACCEPT.split(',').includes(file.type)) return 'Solo se aceptan PDF o imágenes (JPG, PNG, WebP o GIF).';
  return null;
}
