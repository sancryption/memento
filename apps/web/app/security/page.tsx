'use client';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useSession } from '@/components/session';
import { auth } from '@/lib/auth';
export default function Security() {
  const { session, end, signOut, offline } = useSession();
  const [message, say] = useState('');
  const [busy, set] = useState(false);
  const sessions = useQuery({
    queryKey: [session.userId, 'sessions'],
    retry: false,
    queryFn: async ({ signal }) => {
      try {
        return await auth.listAuthSessions(session.accessToken);
      } catch (e) {
        if (!signal.aborted && String(e).endsWith('401')) end();
        throw e;
      }
    },
  });
  return (
    <>
      <div className="desktop-split">
        <header>
          <h1>Account and security</h1>
          <button onClick={() => void signOut()}>Sign out</button>
        </header>
        <section>
          <h2>Sessions</h2>
          <p>Confirm your password to revoke a session. Revoking this session signs you out.</p>
          <p role="status">
            {sessions.isPaused
              ? 'Offline'
              : sessions.isPending
                ? 'Loading…'
                : sessions.isError
                  ? 'Sessions unavailable. Previously loaded sessions may be stale.'
                  : message}
          </p>
          {sessions.isError && <button onClick={() => void sessions.refetch()}>Retry</button>}
          {sessions.isSuccess && !sessions.data.data.length && (
            <p className="panel">No sessions reported.</p>
          )}
          {sessions.data?.data.map((row) => (
            <form
              key={row.id}
              className="panel"
              onSubmit={async (e) => {
                e.preventDefault();
                if (offline || !sessions.isSuccess) return;
                const form = e.currentTarget;
                const password = String(new FormData(form).get('password'));
                form.reset();
                set(true);
                say('Checking password…');
                try {
                  await auth.establishRecentAuthentication({ password }, session.accessToken);
                  await auth.revokeAuthSession(row.id, session.accessToken);
                  await sessions.refetch();
                  say('Session revoked.');
                } catch {
                  say('Could not confirm revocation. Check your password and connection.');
                } finally {
                  set(false);
                }
              }}
            >
              <h2>Started {new Date(row.createdAt).toLocaleString()}</h2>
              <p>Expires {new Date(row.expiresAt).toLocaleString()}</p>
              <label>
                Current password
                <input type="password" autoComplete="current-password" name="password" required />
              </label>
              <button disabled={busy || offline || !sessions.isSuccess}>Revoke session</button>
            </form>
          ))}
        </section>
      </div>
    </>
  );
}
