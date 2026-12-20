import { ShellNotice } from '@/components/shell-notice';

export default function Page() {
  return (
    <ShellNotice
      title="Optional Encrypted Vault"
      description="Disabled by default; opt-in client-side encrypted object storage (Phase 11)."
    />
  );
}
