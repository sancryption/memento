import {
  CleanupDisabledModule,
  EmptyMetadataModule,
  PageHeader,
} from '@/components/page-primitives';

export default function CleanupPage() {
  return (
    <div className="max-w-3xl space-y-6">
      <PageHeader kicker="0 items" title="Cleanup Review" />
      <CleanupDisabledModule note="Review only. No files will change. Web never deletes, moves, or accesses local files directly." />

      <div className="flex items-baseline justify-between px-1">
        <h2 className="font-heading text-[16.5px] font-semibold text-[var(--ink)]">
          Waiting for review
        </h2>
        <span className="text-[13px] text-[var(--ink-meta)] tabular-nums">0</span>
      </div>

      <EmptyMetadataModule
        title="Nothing due"
        description="No review batches are loaded. Connect a backend account to inspect device-scoped cleanup reviews."
      />
    </div>
  );
}
