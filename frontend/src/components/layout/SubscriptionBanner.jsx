import React, { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, Lock } from 'lucide-react';
import useAuth from '../../hooks/useAuth';
import useLoad from '../../hooks/useLoad';
import useStoreTemplate from '../../hooks/useStoreTemplate';
import { getMySubscriptionApi } from '../../services/subscriptionsApi';
import { SUBSCRIPTION_READ_ONLY_EVENT } from '../../services/http';
import { subscriptionBanner } from '../../utils/subscriptionStatus';
import { Badge, cx } from '../ui';

const REFRESH_MS = 5 * 60 * 1000;

const TONES = {
  warning: 'bg-amber-50 dark:bg-amber-500/10 border-amber-200 dark:border-amber-500/20 text-amber-800 dark:text-amber-300',
  danger: 'bg-red-50 dark:bg-red-500/10 border-red-200 dark:border-red-500/20 text-red-700 dark:text-red-300',
};

/** Store-wide notice for a trial, grace period or read-only store. Renders nothing for ACTIVE, no subscription or errors. */
export default function SubscriptionBanner() {
  const { user } = useAuth();
  const { inheritsPlan } = useStoreTemplate();
  const { data: subscription, reload } = useLoad(getMySubscriptionApi, [], { initial: null, autoRefresh: REFRESH_MS });

  // A 403 SubscriptionReadOnly means the state changed while the person was working.
  useEffect(() => {
    const onReadOnly = () => reload();
    window.addEventListener(SUBSCRIPTION_READ_ONLY_EVENT, onReadOnly);
    return () => window.removeEventListener(SUBSCRIPTION_READ_ONLY_EVENT, onReadOnly);
  }, [reload]);

  const banner = subscriptionBanner(subscription);
  if (!banner) return null;
  const Icon = banner.tone === 'danger' ? Lock : AlertTriangle;

  return (
    <div role="status" className={cx('mx-4 sm:mx-6 lg:mx-8 mt-4 px-4 py-3 rounded-2xl border text-xs font-bold flex flex-wrap items-center gap-x-3 gap-y-1', TONES[banner.tone])}>
      <Icon className="w-4 h-4 shrink-0" />
      <span>{banner.text}</span>
      {inheritsPlan ? (
        <Badge tone={banner.tone}>El plan se maneja desde el local principal.</Badge>
      ) : user?.role === 'ADMINISTRATOR' ? (
        <Link to="/plan" className="underline">Ir a Mi plan</Link>
      ) : (
        <Badge tone={banner.tone}>Pídele al administrador del local que renueve el plan.</Badge>
      )}
    </div>
  );
}
