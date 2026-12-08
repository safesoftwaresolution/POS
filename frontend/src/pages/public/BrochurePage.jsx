import React from 'react';
import { useParams } from 'react-router-dom';
import { ExternalLink, FileText } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import { getPublicBrochureApi } from '../../services/publicApi';
import { isImageType } from '../../utils/brochure';
import { Card, EmptyState } from '../../components/ui';
import PublicLayout from './PublicLayout';

/** Catálogo público de un local (`/catalogo/:code`): sin sesión, solo el nombre del local y sus archivos en orden. */
export default function BrochurePage() {
  const { code } = useParams();
  const { data, loading, error } = useLoad(() => getPublicBrochureApi(code), [code]);

  return (
    <PublicLayout>
      {loading && <p className="py-16 text-center text-xs font-bold text-ink-muted">Cargando catálogo...</p>}

      {!loading && (error || !data) && (
        <EmptyState
          icon={FileText}
          title="Catálogo no disponible"
          description="Esta dirección no existe, cambió o el local no tiene su catálogo disponible."
        />
      )}

      {!loading && data && (
        <div className="space-y-6">
          <h1 className="text-2xl font-black text-ink">{data.storeName}</h1>

          {data.files.length === 0 ? (
            <EmptyState icon={FileText} title="Sin archivos todavía" description="Este local aún no ha publicado su catálogo." />
          ) : (
            data.files.map((file) => (
              <Card key={file.url} className="space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <h2 className="text-sm font-extrabold text-ink">{file.title}</h2>
                  <a href={file.url} target="_blank" rel="noopener noreferrer"
                    className="inline-flex items-center gap-1 text-xs font-bold text-brand hover:underline">
                    Abrir <ExternalLink className="w-3.5 h-3.5" />
                  </a>
                </div>
                {isImageType(file.contentType) && (
                  <img src={file.url} alt={file.title} loading="lazy" className="w-full rounded-2xl border border-line" />
                )}
              </Card>
            ))
          )}
        </div>
      )}
    </PublicLayout>
  );
}
