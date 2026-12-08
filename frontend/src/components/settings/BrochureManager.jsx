import React, { useRef, useState } from 'react';
import { ArrowDown, ArrowUp, Copy, FileText, Image as ImageIcon, RefreshCw, Trash2, Upload } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import useTransientFlag from '../../hooks/useTransientFlag';
import {
  deleteBrochureApi, getBrochureLinkApi, listBrochuresApi, regenerateBrochureLinkApi, reorderBrochuresApi,
  uploadBrochureApi,
} from '../../services/brochuresApi';
import {
  BROCHURE_ACCEPT, MAX_BROCHURE_FILES, brochureFileProblem, brochurePageUrl, formatFileSize, isImageType, moveId,
} from '../../utils/brochure';
import { Button, Card } from '../ui';

/** Catálogo del local: subir, ordenar y eliminar archivos, y la dirección pública que se comparte. Solo ADMINISTRATOR. */
export default function BrochureManager() {
  const { confirm } = useModal();
  const inputRef = useRef(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [copied, flashCopied] = useTransientFlag(2000);

  const { data, loading, reload } = useLoad(
    async () => {
      const [files, link] = await Promise.all([listBrochuresApi(), getBrochureLinkApi()]);
      return { files, link };
    },
    [],
    { initial: { files: [], link: null } },
  );
  const { files, link } = data;
  const pageUrl = link ? brochurePageUrl(window.location.origin, link.code) : '';

  // Toda acción que cambia el catálogo pasa por aquí: una a la vez, con el error a la vista y la lista releída.
  const run = async (action) => {
    setBusy(true);
    setError('');
    try {
      await action();
      await reload();
    } catch (err) {
      setError(err.message || 'No se pudo completar la acción. Intenta de nuevo.');
    } finally {
      setBusy(false);
    }
  };

  const handleFile = (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    const problem = brochureFileProblem(file, files.length);
    if (problem) {
      setError(problem);
      return;
    }
    run(() => uploadBrochureApi(file));
  };

  const handleMove = (index, delta) => {
    const ids = files.map((f) => f.id);
    const next = moveId(ids, index, delta);
    if (next !== ids) run(() => reorderBrochuresApi(next));
  };

  const handleDelete = async (file) => {
    const ok = await confirm(`¿Eliminar "${file.title}"? También se borra del almacenamiento y deja de verse en tu página pública.`, {
      title: 'Eliminar archivo',
    });
    if (ok) run(() => deleteBrochureApi(file.id));
  };

  const handleRegenerate = async () => {
    const ok = await confirm('La dirección actual dejará de funcionar. Quien la tenga guardada ya no podrá ver tu catálogo.', {
      title: 'Generar dirección nueva',
    });
    if (ok) run(() => regenerateBrochureLinkApi());
  };

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(pageUrl);
      flashCopied();
    } catch {
      setError('No se pudo copiar. Selecciona la dirección y cópiala a mano.');
    }
  };

  return (
    <Card className="space-y-4">
      <div>
        <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
          <FileText className="w-4 h-4 text-brand" /> Catálogo / Brochure
        </h3>
        <p className="text-xs text-ink-soft font-medium mt-1">
          Sube tu catálogo en PDF o imágenes y comparte una sola dirección con tus clientes. Hasta {MAX_BROCHURE_FILES} archivos de 10 MB.
        </p>
      </div>

      {error && <p role="alert" className="text-xs font-bold text-red-600 dark:text-red-400">{error}</p>}

      {loading ? (
        <p className="py-4 text-xs font-bold text-ink-muted">Cargando catálogo...</p>
      ) : (
        <>
          {files.length === 0 ? (
            <p className="text-xs text-ink-muted font-semibold">Aún no has subido archivos.</p>
          ) : (
            <ul className="divide-y divide-line border border-line rounded-2xl">
              {files.map((file, index) => (
                <li key={file.id} className="flex items-center gap-3 p-3">
                  <span className="text-ink-muted">
                    {isImageType(file.contentType) ? <ImageIcon className="w-4 h-4" /> : <FileText className="w-4 h-4" />}
                  </span>
                  <div className="min-w-0 flex-1">
                    <a href={file.url} target="_blank" rel="noopener noreferrer" className="block truncate text-xs font-bold text-ink hover:underline">
                      {file.title}
                    </a>
                    <span className="text-[10px] font-semibold text-ink-muted">{formatFileSize(file.sizeBytes)}</span>
                  </div>
                  <Button variant="ghost" size="sm" icon={ArrowUp} aria-label={`Subir ${file.title}`}
                    disabled={busy || index === 0} onClick={() => handleMove(index, -1)} />
                  <Button variant="ghost" size="sm" icon={ArrowDown} aria-label={`Bajar ${file.title}`}
                    disabled={busy || index === files.length - 1} onClick={() => handleMove(index, 1)} />
                  <Button variant="ghost" size="sm" icon={Trash2} aria-label={`Eliminar ${file.title}`}
                    disabled={busy} onClick={() => handleDelete(file)} />
                </li>
              ))}
            </ul>
          )}

          <div>
            <Button variant="outline" icon={Upload} loading={busy} disabled={files.length >= MAX_BROCHURE_FILES}
              onClick={() => inputRef.current?.click()}>
              Subir archivo
            </Button>
            <input ref={inputRef} type="file" accept={BROCHURE_ACCEPT} className="hidden" onChange={handleFile} />
          </div>

          {link && (
            <div className="space-y-2 border-t border-line pt-4">
              <p className="text-xs font-bold text-ink">Dirección para compartir</p>
              <div className="flex flex-wrap items-center gap-2">
                <input readOnly value={pageUrl} aria-label="Dirección pública del catálogo"
                  onFocus={(e) => e.target.select()}
                  className="flex-1 min-w-[12rem] p-2.5 bg-page border border-line rounded-2xl text-xs font-mono text-ink" />
                <Button variant="solid" icon={Copy} onClick={handleCopy}>{copied ? 'Copiada' : 'Copiar'}</Button>
                <Button variant="soft" icon={RefreshCw} disabled={busy} onClick={handleRegenerate}>Generar nueva</Button>
              </div>
              <p className="text-[11px] text-ink-muted font-semibold">
                Quien tenga esta dirección ve el nombre de tu local y estos archivos, sin iniciar sesión.
                {files.length === 0 && ' Mientras no subas archivos, la página aparecerá vacía.'}
              </p>
            </div>
          )}
        </>
      )}
    </Card>
  );
}
