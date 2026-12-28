import type { ReactNode } from 'react';
import { IconCheck, IconLock } from '@/components/icons';

export function PageHeader({
  kicker,
  title,
  subtitle,
}: {
  kicker?: string;
  title: string;
  subtitle?: string;
}) {
  return (
    <header className="mb-6">
      {kicker && <p className="mb-0.5 text-[13px] font-medium text-[var(--ink-meta)]">{kicker}</p>}
      <h1 className="font-heading text-[27px] font-bold leading-[1.12] tracking-[-0.016em] text-[var(--ink)] md:text-[32px]">
        {title}
      </h1>
      {subtitle && (
        <p className="mt-2 max-w-[68ch] text-[14.5px] leading-[1.48] text-[var(--ink-secondary)]">
          {subtitle}
        </p>
      )}
    </header>
  );
}

export function CleanupDisabledModule({
  note = 'Review only. No files will change.',
  actionLabel = 'Move to trash · Disabled',
}: {
  note?: string;
  actionLabel?: string;
}) {
  return (
    <section className="m-module p-5 md:p-6" aria-label="Cleanup disabled">
      <div className="flex items-center gap-2.5">
        <IconLock size={18} className="text-[var(--ink)]" />
        <h2 className="font-heading text-[17px] font-semibold tracking-[-0.015em] text-[var(--ink)]">
          Cleanup disabled
        </h2>
      </div>
      <p className="mt-1.5 text-[14px] leading-[1.46] text-[var(--ink-secondary)]">{note}</p>
      <div className="mt-4">
        <button type="button" disabled aria-disabled="true" className="m-btn m-btn-disabled w-full sm:w-auto">
          {actionLabel}
        </button>
      </div>
    </section>
  );
}

export function EmptyMetadataModule({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <section className="m-module flex flex-col items-center px-6 py-8 text-center">
      <IconCheck size={24} className="text-[var(--ink)]" />
      <h2 className="font-heading mt-2.5 text-[17px] font-semibold text-[var(--ink)]">{title}</h2>
      <p className="mt-1 max-w-[46ch] text-[13.5px] leading-[1.46] text-[var(--ink-meta)]">
        {description}
      </p>
      {action && <div className="mt-4">{action}</div>}
    </section>
  );
}

export function GroupSection({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <section className="mt-6">
      <h2 className="mb-2 px-1 text-[12.5px] font-semibold text-[var(--ink-meta)]">{label}</h2>
      <div className="m-module overflow-hidden">{children}</div>
    </section>
  );
}
