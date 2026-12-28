import { ShellNotice } from '@/components/shell-notice';

export default function AuthPage() {
  return (
    <ShellNotice
      kicker="Account"
      title="Sign in"
      description="Self-hosted email and password authentication (Argon2id with secure HttpOnly session cookies). Paste and password managers are supported."
      statusTitle="Not connected"
      statusNote="This web shell is not yet wired to the authentication server. No refresh tokens are stored in browser localStorage."
      backHref="/"
      backLabel="Back to home"
    />
  );
}
