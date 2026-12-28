import { ShellNotice } from '@/components/shell-notice';

export default function SecurityPage() {
  return (
    <ShellNotice
      kicker="Account"
      title="Account & security"
      description="Active sessions, device revocation, and recent authentication requirements for permanent deletion."
      statusTitle="Not connected"
      statusNote="Security controls require an active authenticated backend session."
    />
  );
}
