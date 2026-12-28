import { ShellNotice } from '@/components/shell-notice';

export default function HistoryPage() {
  return (
    <ShellNotice
      kicker="Receipts"
      title="Cleanup history"
      description="Verified device receipts, restore requests, and separate permanent deletion logs."
      statusTitle="Nothing recorded"
      statusNote="Success is recorded only after a device reports a verified receipt. No backend history is connected yet."
    />
  );
}
