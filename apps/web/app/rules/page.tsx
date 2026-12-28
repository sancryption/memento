import { ShellNotice } from '@/components/shell-notice';

export default function RulesPage() {
  return (
    <ShellNotice
      kicker="Schedules"
      title="Expiration rules"
      description="Default expiration rules with conflict validation. Expiration only creates review eligibility and never deletes files automatically."
      statusTitle="Not connected"
      statusNote="Backend rule synchronization is not connected in this web shell."
    />
  );
}
