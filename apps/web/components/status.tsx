import { IconAlertCircle, IconLock } from '@/components/icons';

export type InlineStatusVariant =
  | 'expiring'
  | 'review'
  | 'conflict'
  | 'active'
  | 'offline'
  | 'sync'
  | 'locked'
  | 'kept';

export function InlineStatus({
  variant,
  label,
}: {
  variant: InlineStatusVariant;
  label: string;
}) {
  if (variant === 'review' || variant === 'conflict') {
    return (
      <span className="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-[var(--review-warning)]">
        <IconAlertCircle size={14} />
        <span>{label}</span>
      </span>
    );
  }

  if (variant === 'locked') {
    return (
      <span className="inline-flex items-center gap-1.5 text-[12.5px] font-medium text-[var(--ink-meta)]">
        <IconLock size={13} />
        <span>{label}</span>
      </span>
    );
  }

  if (variant === 'kept') {
    return <span className="text-[12.5px] font-medium text-[var(--ink-meta)]">{label}</span>;
  }

  const dotColor =
    variant === 'expiring'
      ? 'bg-[var(--accent-dot)]'
      : variant === 'active'
        ? 'bg-[var(--success)]'
        : 'bg-[var(--pending)]';

  const textColor =
    variant === 'expiring' || variant === 'active'
      ? 'text-[var(--ink)]'
      : 'text-[var(--ink-meta)]';

  return (
    <span className={`inline-flex items-center gap-1.5 text-[12.5px] font-medium ${textColor}`}>
      <span className={`h-[6px] w-[6px] shrink-0 rounded-full ${dotColor}`} aria-hidden="true" />
      <span>{label}</span>
    </span>
  );
}
