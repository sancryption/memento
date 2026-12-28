import Link from 'next/link';
import {
  IconChevronRight,
  IconDevices,
  IconLibrary,
  IconLock,
  IconTimeline,
} from '@/components/icons';
import { CleanupDisabledModule } from '@/components/page-primitives';

export default function HomePage() {
  return (
    <div className="space-y-6">
      <header className="max-w-2xl">
        <p className="mb-1 text-[13px] font-medium text-[var(--ink-meta)]">
          Metadata control plane
        </p>
        <h1 className="font-heading text-[32px] font-bold leading-[1.1] tracking-[-0.02em] text-[var(--ink)] md:text-[38px]">
          Memento
        </h1>
        <p className="mt-3 text-[15px] leading-[1.52] text-[var(--ink-secondary)]">
          This web app is the synchronized metadata control plane for Memento. It does not monitor
          local filesystems, store local-only media, or delete files when items expire.
        </p>
      </header>

      {/* Asymmetric soft-greige modules */}
      <section className="grid gap-3 md:grid-cols-12" aria-label="Control plane sections">
        <Link
          href="/dashboard"
          className="m-module flex flex-col justify-between gap-8 p-6 no-underline transition-colors hover:bg-[var(--module-pressed)] md:col-span-7"
        >
          <div className="flex items-start justify-between">
            <IconLibrary size={24} className="text-[var(--ink)]" />
            <span className="m-round-btn m-round-btn-subtle h-[38px] w-[38px]" aria-hidden="true">
              <IconChevronRight size={17} />
            </span>
          </div>
          <div>
            <h2 className="font-heading text-[20px] font-bold tracking-[-0.015em] text-[var(--ink)]">
              Library
            </h2>
            <p className="mt-1 text-[14px] text-[var(--ink-meta)]">
              Synchronized expiration metadata across your devices.
            </p>
          </div>
        </Link>

        <div className="grid gap-3 md:col-span-5">
          <Link
            href="/calendar"
            className="m-module flex items-center justify-between gap-4 p-5 no-underline transition-colors hover:bg-[var(--module-pressed)]"
          >
            <div className="flex items-center gap-3.5">
              <IconTimeline size={21} className="text-[var(--ink)]" />
              <div>
                <h2 className="font-heading text-[16.5px] font-bold text-[var(--ink)]">Timeline</h2>
                <p className="text-[13px] text-[var(--ink-meta)]">Virtual calendar view</p>
              </div>
            </div>
            <IconChevronRight size={17} className="text-[var(--ink-meta)]" />
          </Link>

          <Link
            href="/devices"
            className="m-module flex items-center justify-between gap-4 p-5 no-underline transition-colors hover:bg-[var(--module-pressed)]"
          >
            <div className="flex items-center gap-3.5">
              <IconDevices size={21} className="text-[var(--ink)]" />
              <div>
                <h2 className="font-heading text-[16.5px] font-bold text-[var(--ink)]">Devices</h2>
                <p className="text-[13px] text-[var(--ink-meta)]">Status and sync queue</p>
              </div>
            </div>
            <IconChevronRight size={17} className="text-[var(--ink-meta)]" />
          </Link>
        </div>
      </section>

      <div className="flex flex-wrap gap-3">
        <Link href="/cleanup" className="m-btn m-btn-primary">
          Open Cleanup Review
        </Link>
        <Link href="/settings" className="m-btn m-btn-quiet">
          Settings
        </Link>
        <Link href="/auth" className="m-btn m-btn-quiet">
          <IconLock size={16} />
          <span>Sign in</span>
        </Link>
      </div>

      <CleanupDisabledModule note="Review only. No files will change. Cleanup runs only on native devices after explicit approval." />
    </div>
  );
}
