'use client';
import {
  createContext,
  useContext,
  useEffect,
  useState,
  useCallback,
  useRef,
  type ReactNode,
} from 'react';
import { useRouter, usePathname } from 'next/navigation';
import { useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { auth, base, serializeSession } from '@/lib/auth';
import { getWebEnv } from '@/lib/env';
import { fields, modes, type Mode } from '@/lib/display';
import type { AuthSessionDto } from '../../../packages/generated-clients/typescript';
import { AppShell } from './app-shell';

function localStack() {
  return (
    getWebEnv().NEXT_PUBLIC_APP_ENV === 'local' &&
    base === 'http://localhost:3001/v1' &&
    ['http://localhost:3000', 'http://127.0.0.1:3000'].includes(window.location.origin)
  );
}

const Context = createContext<{
  offline: boolean;
  zone: string;
  setZone: (zone: string) => void;
  session: AuthSessionDto;
  end: () => void;
  signOut: () => Promise<void>;
} | null>(null);
export function useSession() {
  const value = useContext(Context);
  if (!value) throw Error('Session required');
  return value;
}
export function SessionGate({ children }: { children: ReactNode }) {
  const [session, set] = useState<AuthSessionDto>();
  const [zone, setZone] = useState('UTC');
  const [offline, setOffline] = useState(false);
  const [checking, check] = useState(true);
  const [notice, say] = useState('');
  const cache = useQueryClient();
  const router = useRouter();
  const path = usePathname();
  const generation = useRef(0);
  const channel = useRef<BroadcastChannel | null>(null);
  const change = useCallback(
    (next?: AuthSessionDto, message = '') => {
      generation.current++;
      cache.clear();
      if (!next) setZone('UTC');
      set(next);
      check(false);
      say(message);
    },
    [cache],
  );
  const end = useCallback(
    () => change(undefined, 'Session expired or revoked. Sign in again.'),
    [change],
  );
  const restore = useCallback(
    (previous?: AuthSessionDto) => {
      const id = ++generation.current;
      void serializeSession(async () => {
        if (id !== generation.current) return;
        try {
          const next = await auth.refreshAuthSession();
          if (id !== generation.current) return;
          if (previous && previous.userId !== next.userId) return end();
          change(next);
        } catch (e) {
          if (id === generation.current)
            change(
              undefined,
              String(e).endsWith('401')
                ? previous
                  ? 'Session expired or revoked. Sign in again.'
                  : ''
                : localStack()
                  ? window.location.hostname === '127.0.0.1'
                    ? 'Open http://localhost:3000/auth to sign in. The local API requires that address.'
                    : 'Unable to check your session. Check that the local API is running on port 3001 and retry.'
                  : 'Unable to check your session. Check your connection and retry.',
            );
        }
      });
    },
    [change, end],
  );
  useEffect(() => {
    const sync = () => setOffline(!navigator.onLine);
    sync();
    window.addEventListener('online', sync);
    window.addEventListener('offline', sync);
    const bus = new BroadcastChannel('memento-session');
    channel.current = bus;
    bus.onmessage = end;
    const resume = (e: PageTransitionEvent) => {
      if (e.persisted) end();
    };
    window.addEventListener('pageshow', resume);
    restore();
    return () => {
      generation.current++;
      bus.close();
      window.removeEventListener('online', sync);
      window.removeEventListener('offline', sync);
      window.removeEventListener('pageshow', resume);
    };
  }, [restore, end]);
  useEffect(() => {
    if (!checking && !session && path !== '/auth') router.replace('/auth');
    if (session && (path === '/auth' || path === '/')) router.replace('/dashboard');
  }, [checking, session, path, router]);
  useEffect(() => {
    if (!session) return;
    const timer = setTimeout(
      () => restore(session),
      Math.max(0, Date.parse(session.expiresAt) - Date.now() - 30000),
    );
    const id = generation.current;
    const validate = () => {
      if (document.hidden || !navigator.onLine) return;
      void auth.listAuthSessions(session.accessToken).catch((e) => {
        if (id === generation.current && String(e).endsWith('401')) end();
      });
    };
    const interval = setInterval(validate, 60000);
    window.addEventListener('focus', validate);
    return () => {
      clearInterval(interval);
      clearTimeout(timer);
      window.removeEventListener('focus', validate);
    };
  }, [session, restore, end]);
  async function signOut() {
    const id = generation.current;
    try {
      await serializeSession(() => auth.logoutSession(session?.accessToken));
      if (id === generation.current) {
        channel.current?.postMessage('changed');
        change();
      }
    } catch (e) {
      if (id === generation.current) {
        if (String(e).endsWith('401')) end();
        else say('Sign-out failed. Reconnect and try again.');
      }
    }
  }
  if (checking) return <main role="status">Checking session…</main>;
  if (!session)
    return (
      <main className="product mx-auto max-w-md px-5 py-16">
        <h1>Memento</h1>
        <p role="status">{notice}</p>
        {notice.includes('retry') && <button onClick={() => restore()}>Retry</button>}
        <Access
          onLogin={(next) => {
            channel.current?.postMessage('changed');
            change(next);
          }}
        />
      </main>
    );
  return (
    <Context.Provider value={{ offline, zone, setZone, session, end, signOut }}>
      <AppShell>
        <div className="product" key={session.userId}>
          <p className="min-h-6" role="status">
            {offline ? 'Offline. Displayed data may be stale. Changes cannot be queued.' : ''}
          </p>
          <p role="alert">{notice}</p>
          {children}
        </div>
      </AppShell>
    </Context.Provider>
  );
}
function Access({ onLogin }: { onLogin: (session: AuthSessionDto) => void }) {
  const [mode, select] = useState<Mode>('Sign in');
  const [message, say] = useState('');
  const {
    register,
    handleSubmit,
    reset,
    formState: { isSubmitting },
  } = useForm<{ email: string; password: string; token: string }>({ shouldUnregister: true });
  const schema = fields(mode);
  return (
    <section className="panel">
      <h2>{mode}</h2>
      <form
        noValidate
        onSubmit={handleSubmit(async (values) => {
          const parsed = schema.safeParse(values);
          if (!parsed.success) return say(parsed.error.issues[0]?.message ?? 'Check your details.');
          const { email, password, token } = values;
          say('Working…');
          try {
            switch (mode) {
              case 'Sign in':
                return onLogin(
                  await serializeSession(() => auth.createAuthSession({ email, password })),
                );
              case 'Register':
                await auth.registerAccount({ email, password });
                select('Verify email');
                break;
              case 'Verify email':
                await auth.verifyEmail({ token: token.trim() });
                select('Sign in');
                break;
              case 'Forgot password':
                await auth.requestPasswordReset({ email });
                select('Reset password');
                break;
              case 'Reset password':
                await auth.completePasswordReset({ token: token.trim(), newPassword: password });
                select('Sign in');
            }
            reset();
            say(
              mode === 'Register' || mode === 'Forgot password'
                ? localStack()
                  ? 'Local development uses a private mailbox instead of email. If eligible, find your code in secrets/mailbox using the local mailbox reader.'
                  : 'If eligible, check your email for a code.'
                : 'Complete. Sign in to continue.',
            );
          } catch {
            say('Request failed. Check your details and connection, then try again.');
          }
        })}
      >
        {!schema.shape.email.isOptional() && (
          <label>
            Email
            <input type="email" autoComplete="email" {...register('email')} />
          </label>
        )}
        {!schema.shape.token.isOptional() && (
          <label>
            One-time code
            <input autoComplete="one-time-code" {...register('token')} />
          </label>
        )}
        {!schema.shape.password.isOptional() && (
          <label>
            {mode === 'Sign in' ? 'Password' : 'New password (12 or more characters)'}
            <input
              type="password"
              autoComplete={mode === 'Sign in' ? 'current-password' : 'new-password'}
              {...register('password')}
            />
          </label>
        )}
        <p className="min-h-6" role="alert">
          {message}
        </p>
        <button disabled={isSubmitting}>{mode}</button>
      </form>
      <div className="flex flex-wrap">
        {modes
          .filter((m) => m !== mode)
          .map((m) => (
            <button
              key={m}
              disabled={isSubmitting}
              onClick={() => {
                reset();
                say('');
                select(m);
              }}
            >
              {m}
            </button>
          ))}
      </div>
    </section>
  );
}
