import { ShellNotice } from '@/components/shell-notice';

export default function StoragePage() {
  return (
    <ShellNotice
      kicker="Vault · Off"
      title="Encrypted vault"
      description="Optional opt-in client-side encrypted storage. Local and vault deletion remain separate scopes."
      statusTitle="Unavailable"
      statusNote="Encrypted vault is disabled by default (vault flag is false). Local-only media and thumbnails are never uploaded."
    />
  );
}
