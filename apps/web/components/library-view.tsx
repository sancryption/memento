'use client';

import Link from 'next/link';
import { useState } from 'react';
import {
  IconChevronRight,
  IconClock,
  IconLock,
  IconSearch,
  IconTimeline,
} from '@/components/icons';
import { CleanupDisabledModule, EmptyMetadataModule } from '@/components/page-primitives';

const TABS = [
  { id: 'all', label: 'All' },
  { id: 'week', label: 'This week' },
  { id: 'expiring', label: 'Expiring soon' },
  { id: 'review', label: 'Review' },
  { id: 'kept', label: 'Kept forever' },
] as const;

export function LibraryMetadataView() {
  const [activeTab, setActiveTab] = useState<(typeof TABS)[number]['id']>('all');
  const [query, setQuery] = useState('');

  return (
    <div className="space-y-6">
      {/* Asymmetric soft-greige summary modules */}
      <section className="grid gap-3 md:grid-cols-12" aria-label="Metadata summary">
        <Link
          href="/calendar"
          className="m-module flex flex-col justify-between gap-6 p-5 no-underline transition-colors hover:bg-[var(--module-pressed)] md:col-span-6"
        >
          <div className="flex items-start justify-between">
            <IconTimeline size={23} className="text-[var(--ink)]" />
            <span className="m-round-btn m-round-btn-subtle h-[36px] w-[36px]" aria-hidden="true">
              <IconChevronRight size={16} />
            </span>
          </div>
          <div className="flex items-end justify-between gap-4">
            <div>
              <p className="font-heading text-[16px] font-bold text-[var(--ink)]">Today</p>
              <p className="mt-0.5 text-[13px] text-[var(--ink-meta)]">Not connected to backend data</p>
            </div>
            <p className="font-heading text-[36px] font-semibold leading-none tracking-[-0.02em] text-[var(--ink)] tabular-nums">
              0<span className="ml-1 text-[13px] font-medium text-[var(--ink-meta)]">items</span>
            </p>
          </div>
        </Link>

        <div className="grid grid-cols-2 gap-3 md:col-span-6">
          <button
            type="button"
            onClick={() => setActiveTab('expiring')}
            className="m-module flex flex-col justify-between gap-5 p-4 text-left transition-colors hover:bg-[var(--module-pressed)]"
          >
            <IconClock size={21} className="text-[var(--ink)]" />
            <div>
              <p className="font-heading text-[15.5px] font-bold text-[var(--ink)]">Expiring soon</p>
              <p className="mt-0.5 text-[12.5px] text-[var(--ink-meta)]">Nothing due</p>
            </div>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab('kept')}
            className="m-module flex flex-col justify-between gap-5 p-4 text-left transition-colors hover:bg-[var(--module-pressed)]"
          >
            <IconLock size={21} className="text-[var(--ink)]" />
            <div>
              <p className="font-heading text-[15.5px] font-bold text-[var(--ink)]">Kept forever</p>
              <p className="mt-0.5 text-[12.5px] text-[var(--ink-meta)]">0 synced</p>
            </div>
          </button>
        </div>
      </section>

      {/* Flat search well */}
      <div className="m-module-soft flex min-h-[48px] items-center gap-2.5 px-4">
        <IconSearch size={18} className="shrink-0 text-[var(--ink-meta)]" />
        <label htmlFor="library-search" className="sr-only">
          Search synchronized metadata
        </label>
        <input
          id="library-search"
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search synced media metadata"
          className="min-w-0 flex-1 bg-transparent text-[14.5px] text-[var(--ink)] placeholder:text-[var(--ink-meta)] focus:outline-none"
        />
      </div>

      {/* Text tabs with slim yellow underline */}
      <div
        role="tablist"
        aria-label="Metadata collections"
        className="flex gap-4 overflow-x-auto pb-1 sm:gap-5"
      >
        {TABS.map((tab) => {
          const active = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => setActiveTab(tab.id)}
              className={`relative min-h-[44px] shrink-0 whitespace-nowrap text-[14px] ${
                active ? 'font-bold text-[var(--ink)]' : 'font-medium text-[var(--ink-meta)] hover:text-[var(--ink)]'
              }`}
            >
              {tab.label}
              {active && (
                <span
                  aria-hidden="true"
                  className="absolute bottom-[4px] left-0 right-0 h-[2.5px] rounded-full bg-[var(--accent)]"
                />
              )}
            </button>
          );
        })}
      </div>

      <EmptyMetadataModule
        title={query.trim() ? 'No matches' : 'Nothing due'}
        description={
          query.trim()
            ? 'No synchronized metadata matches your search. Connect a backend account to inspect device metadata.'
            : 'No backend metadata is connected yet. Web never scans local filesystems or fabricates device media.'
        }
        action={
          query.trim() ? (
            <button type="button" onClick={() => setQuery('')} className="m-btn m-btn-primary">
              Clear search
            </button>
          ) : (
            <Link href="/devices" className="m-btn m-btn-primary">
              Open Devices
            </Link>
          )
        }
      />

      <CleanupDisabledModule note="Web is a metadata control plane only. Cleanup disabled. No files will change." />
    </div>
  );
}
