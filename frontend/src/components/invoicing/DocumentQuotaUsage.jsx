import React from 'react';
import { FileText } from 'lucide-react';
import { documentQuotaUsage } from '../../utils/documentQuota';
import { cx } from '../ui';

const BAR_TONES = {
  neutral: 'bg-brand',
  warning: 'bg-amber-500',
  danger: 'bg-red-500',
};

const DETAIL_TONES = {
  neutral: 'text-ink-soft',
  warning: 'text-amber-700 dark:text-amber-400',
  danger: 'text-red-600 dark:text-red-400',
};

/** Yearly electronic-invoice quota of the plan: used / available, a bar and what happens next. */
export default function DocumentQuotaUsage({ quota, className }) {
  const usage = documentQuotaUsage(quota);
  if (!usage) return null;
  return (
    <div className={cx('space-y-2', className)} data-testid="document-quota-usage">
      <p className="text-xs font-extrabold text-ink flex items-center gap-2">
        <FileText className="w-4 h-4 shrink-0 text-brand" />
        {usage.title}
      </p>
      {usage.percent !== null && (
        <div
          className="h-2 rounded-full bg-gray-100 dark:bg-white/10 overflow-hidden"
          role="progressbar"
          aria-label="Facturas electrónicas usadas"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={usage.percent}
        >
          <div className={cx('h-full rounded-full', BAR_TONES[usage.tone])} style={{ width: `${usage.percent}%` }} />
        </div>
      )}
      <p className={cx('text-[11px] font-semibold', DETAIL_TONES[usage.tone])}>{usage.detail}</p>
    </div>
  );
}
