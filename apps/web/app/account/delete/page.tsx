import { ShellNotice } from '@/components/shell-notice';

export default function AccountDeletePage() {
  return (
    <ShellNotice
      kicker="Account"
      title="Export & delete account"
      description="Metadata export and grace-period account deletion controls."
      statusTitle="Not connected"
      statusNote="Account export and deletion require an authenticated backend session and explicit confirmation."
    />
  );
}
