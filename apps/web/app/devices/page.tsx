import Link from 'next/link';
import {
  IconChevronRight,
  IconDevices,
  IconLock,
  IconSync,
  IconWifiOff,
} from '@/components/icons';
import { GroupSection, PageHeader } from '@/components/page-primitives';
import { InlineStatus } from '@/components/status';

export default function DevicesPage() {
  return (
    <div className="max-w-2xl">
      <PageHeader kicker="Control plane" title="Devices & Sync" />

      {/* Sync summary module */}
      <section className="m-module p-5" aria-label="Sync status">
        <div className="flex items-center justify-between gap-4">
          <IconSync size={24} className="text-[var(--ink)]" />
          <button type="button" disabled aria-disabled="true" className="m-btn m-btn-disabled">
            Sync
          </button>
        </div>
        <div className="mt-4">
          <h2 className="font-heading text-[16.5px] font-bold text-[var(--ink)]">Offline</h2>
          <p className="mt-0.5 text-[13px] text-[var(--ink-meta)]">
            Waiting for sync. Backend metadata is not connected in this web shell.
          </p>
        </div>
      </section>

      <GroupSection label="Devices">
        <div className="flex min-h-[62px] items-center gap-3 px-4 py-3">
          <IconDevices size={19} className="shrink-0 text-[var(--ink)]" />
          <div className="min-w-0 flex-1">
            <p className="text-[14.5px] font-semibold text-[var(--ink)]">No devices connected</p>
            <p className="text-[12.5px] text-[var(--ink-meta)]">Sign in to view registered devices</p>
          </div>
          <InlineStatus variant="offline" label="Offline" />
        </div>
      </GroupSection>

      <GroupSection label="Queue & access">
        <div className="m-rule-b flex min-h-[58px] items-center gap-3 px-4 py-3">
          <IconWifiOff size={18} className="shrink-0 text-[var(--ink)]" />
          <div className="min-w-0 flex-1">
            <p className="text-[14.5px] font-semibold text-[var(--ink)]">Offline behavior</p>
            <p className="text-[12.5px] text-[var(--ink-meta)]">
              Queued edits stay Waiting for sync and never appear completed.
            </p>
          </div>
        </div>

        <Link
          href="/cleanup"
          className="flex min-h-[58px] items-center gap-3 px-4 py-3 no-underline transition-colors hover:bg-[var(--module-pressed)]"
        >
          <IconLock size={18} className="shrink-0 text-[var(--ink)]" />
          <div className="min-w-0 flex-1">
            <p className="text-[14.5px] font-semibold text-[var(--ink)]">Local file access</p>
            <p className="text-[12.5px] text-[var(--ink-meta)]">
              Web does not scan folders or run local cleanup.
            </p>
          </div>
          <IconChevronRight size={17} className="text-[var(--ink-meta)]" />
        </Link>
      </GroupSection>
    </div>
  );
}
