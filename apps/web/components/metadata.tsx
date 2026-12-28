'use client';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import Link from 'next/link';
import type {
  LibraryPage,
  LibraryItem,
  HistoryPage,
  DeviceSummaryDto,
  LifecycleReviewDto,
  LifecycleReviewListDto,
} from '../../../packages/generated-clients/typescript';
import { useSession } from './session';
import { auth } from '@/lib/auth';
import { request } from '@/lib/api-client';
import { label, dateOf } from '@/lib/display';

function Data<T>({ path, children }: { path: string; children: (data: T) => ReactNode }) {
  const { session, end } = useSession();
  const q = useQuery({
    queryKey: [session.userId, path],
    queryFn: async ({ signal }) => {
      try {
        return await request<T>(path, session.accessToken, signal);
      } catch (e) {
        if (!signal.aborted && e instanceof Error && e.message === '401') end();
        throw e;
      }
    },
    retry: false,
    refetchInterval: 60000,
  });
  return (
    <>
      <div role="status" className="min-h-6">
        {q.isPaused
          ? 'Offline. Saved information may be stale.'
          : q.isError
            ? 'Data unavailable. Previously loaded details may be stale.'
            : q.isPending
              ? 'Loading…'
              : ''}
      </div>
      {(q.isError || q.isPaused) && <button onClick={() => void q.refetch()}>Retry</button>}
      {q.data !== undefined && children(q.data)}
    </>
  );
}
function pages(path: string, cursor: string | null) {
  return cursor
    ? path + (path.includes('?') ? '&' : '?') + 'cursor=' + encodeURIComponent(cursor)
    : path;
}
function usePages() {
  const [stack, set] = useState<string[]>([]);
  return {
    cursor: stack.at(-1) ?? null,
    nav: (next: string | null) => (
      <div className="flex gap-3">
        {stack.length > 0 && <button onClick={() => set(stack.slice(0, -1))}>Previous page</button>}
        {next && <button onClick={() => set([...stack, next])}>Next page</button>}
      </div>
    ),
  };
}
function Stamp({ s }: { s: string | null }) {
  const { zone } = useSession();
  return s
    ? new Date(s).toLocaleString(undefined, {
        dateStyle: 'medium',
        timeStyle: 'long',
        timeZone: zone,
      })
    : 'Unknown';
}
function Row({ item }: { item: LibraryItem }) {
  const { session, end } = useSession();
  const cache = useQueryClient();
  const [result, say] = useState('');
  const review = ['EXPIRED', 'AWAITING_USER_REVIEW'].includes(item.state);
  async function keep() {
    say('Saving…');
    try {
      await request(
        '/media/' + item.itemId + '/keep-forever',
        session.accessToken,
        undefined,
        item.version,
      );
      say('Saved. Refreshing…');
      await cache.invalidateQueries();
    } catch (e) {
      if (e instanceof Error && e.message === '401') return end();
      say(
        e instanceof Error && e.message === '409'
          ? 'Conflict. Refresh and review the latest version.'
          : 'Update unconfirmed. Refresh before trying again.',
      );
    }
  }
  return (
    <article className="panel flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2>Item {item.itemId.slice(0, 8)}</h2>
        <p>
          {item.byteSize === null ? 'Size unknown' : item.byteSize + ' bytes'} · Version{' '}
          {item.version}
        </p>
        {item.locations.map((loc, i) => (
          <p key={i}>
            Device {loc.deviceId.slice(0, 8)} · {label(loc.availability)}
          </p>
        ))}
        {!item.locations.length && <p>Device availability unknown</p>}
      </div>
      <div>
        <strong className={review ? 'text-[var(--review-warning)]' : ''}>
          {review ? <span aria-hidden="true">⚠︎ </span> : null}
          {label(item.state)}
        </strong>
        {item.expiresAt && (
          <p>
            <Stamp s={item.expiresAt} /> · {item.decisionTimezone} decision
          </p>
        )}
      </div>
      {!item.keepForever &&
        [
          'ACTIVE',
          'EXPIRING_SOON',
          'EXPIRED',
          'AWAITING_USER_REVIEW',
          'AWAITING_DECISION',
        ].includes(item.state) && (
          <button disabled={!!result} onClick={keep}>
            Keep Forever
          </button>
        )}
      <span role="status">{result}</span>
      {result && result !== 'Saving…' && (
        <button
          onClick={async () => {
            await cache.invalidateQueries();
            say('');
          }}
        >
          Refresh
        </button>
      )}
    </article>
  );
}
export function Library({ timeline = false }: { timeline?: boolean }) {
  const [day, select] = useState(dateOf(new Date().toISOString(), 'UTC'));
  const month = day.slice(0, 7);
  const end = new Date(Date.UTC(Number(day.slice(0, 4)), Number(day.slice(5, 7)), 0))
    .toISOString()
    .slice(0, 10);
  return (
    <LibraryMonth
      key={month}
      day={day}
      select={select}
      timeline={timeline}
      path={timeline ? '/calendar?from=' + month + '-01&to=' + end : '/media'}
    />
  );
}
function LibraryMonth({
  day,
  select,
  timeline,
  path,
}: {
  day: string;
  select: (d: string) => void;
  timeline: boolean;
  path: string;
}) {
  const { cursor, nav } = usePages();
  return (
    <>
      <h1>{timeline ? 'Timeline' : 'Library'}</h1>
      <p>Local-only media stays on your devices. Expiration makes an item eligible for review.</p>
      <Data<LibraryPage> path={pages(path, cursor)}>
        {(data) => (
          <>
            {timeline ? (
              <Calendar
                day={day}
                select={select}
                items={data.items}
                partial={!!(cursor || data.nextCursor)}
              />
            ) : data.items.length ? (
              data.items.map((item) => <Row key={item.itemId + item.version} item={item} />)
            ) : (
              <p className="panel">No synchronized items.</p>
            )}
            {nav(data.nextCursor)}
          </>
        )}
      </Data>
    </>
  );
}
function Calendar({
  items,
  partial,
  day,
  select,
}: {
  day: string;
  select: (d: string) => void;
  items: readonly LibraryItem[];
  partial: boolean;
}) {
  const today = dateOf(new Date().toISOString(), 'UTC');

  const [year, month] = day.split('-').map(Number) as [number, number];
  const first = new Date(Date.UTC(year, month - 1, 1));
  const dates = Array.from(
    { length: new Date(Date.UTC(year, month, 0)).getUTCDate() },
    (_, i) => day.slice(0, 8) + String(i + 1).padStart(2, '0'),
  );
  const scheduled = items.filter((i) => i.expiresAt?.startsWith(day));
  return (
    <>
      <section className="panel max-w-lg">
        <h2>
          {first.toLocaleDateString(undefined, { month: 'long', year: 'numeric', timeZone: 'UTC' })}{' '}
          · UTC
        </h2>
        <div className="flex justify-between">
          {[-1, 0, 1].map((n) => (
            <button
              key={n}
              onClick={() =>
                select(
                  n ? new Date(Date.UTC(year, month - 1 + n, 1)).toISOString().slice(0, 10) : today,
                )
              }
            >
              {n < 0 ? 'Previous' : n ? 'Next' : 'Today'}
            </button>
          ))}
        </div>
        <div className="grid grid-cols-7 text-center">
          {['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'].map((d) => (
            <span key={d}>{d}</span>
          ))}
        </div>
        <div role="listbox" aria-label="Expiration date" className="grid grid-cols-7">
          {dates.map((d, i) => {
            const group = items.filter((x) => x.expiresAt?.startsWith(d));
            const review = group.some((x) => ['EXPIRED', 'AWAITING_USER_REVIEW'].includes(x.state));
            return (
              <button
                className={review ? 'text-[var(--review-warning)]' : ''}
                role="option"
                aria-selected={d === day}
                aria-current={d === today ? 'date' : undefined}
                aria-label={
                  d + ', ' + group.length + ' scheduled' + (review ? ', review required' : '')
                }
                style={i ? {} : { gridColumnStart: first.getUTCDay() + 1 }}
                key={d}
                onKeyDown={(e) => {
                  const step = (
                    { ArrowRight: 1, ArrowLeft: -1, ArrowUp: -7, ArrowDown: 7 } as Record<
                      string,
                      number
                    >
                  )[e.key];
                  if (step && dates[i + step]) {
                    e.preventDefault();
                    select(dates[i + step]!);
                    e.currentTarget.parentElement?.querySelectorAll('button')[i + step]?.focus();
                  }
                }}
                onClick={() => select(d)}
              >
                {i + 1}
                {review ? '!' : group.length ? '•' : ''}
              </button>
            );
          })}
        </div>
        <p>• Scheduled · ! Review required</p>
      </section>
      {partial && <p>This month spans multiple pages. Check each page for additional dates.</p>}
      <h2>{day}</h2>
      {scheduled.length ? (
        scheduled.map((item) => <Row key={item.itemId + item.version} item={item} />)
      ) : (
        <p>No scheduled items on this page.</p>
      )}
    </>
  );
}
function RevokeDevice({ id }: { id: string }) {
  const { session } = useSession();
  const cache = useQueryClient();
  const [message, say] = useState('');
  return (
    <details>
      <summary>Revoke device access</summary>
      <form
        onSubmit={async (e) => {
          e.preventDefault();
          const form = e.currentTarget;
          const values = new FormData(form);
          form.reset();
          say('Checking…');
          try {
            await auth.establishRecentAuthentication(
              { password: String(values.get('password')) },
              session.accessToken,
            );
            await request(
              '/devices/' + encodeURIComponent(id) + '/revoke',
              session.accessToken,
              undefined,
              values.get('reason') === 'LOST' ? 'LOST' : 'REMOVED',
            );
            say('Access revoked.');
            await cache.invalidateQueries({ queryKey: [session.userId] });
          } catch {
            say('Revocation unconfirmed. Check your password and refresh the device list.');
          }
        }}
      >
        <p>Device {id} will lose sync access. Local files will stay on the device.</p>
        <label>
          Reason
          <select name="reason">
            <option value="REMOVED">Removed</option>
            <option value="LOST">Lost</option>
          </select>
        </label>
        <label>
          Current password
          <input name="password" type="password" autoComplete="current-password" required />
        </label>
        <button disabled={message === 'Checking…' || message === 'Access revoked.'}>
          Confirm revocation
        </button>
        <p role="status">{message}</p>
      </form>
    </details>
  );
}
export function Devices() {
  return (
    <>
      <h1>Devices and sync</h1>
      <p>
        Last seen records contact. The sync sequence does not confirm a local operation. Last
        successful sync time is unavailable.
      </p>
      <Data<DeviceSummaryDto[]> path="/devices">
        {(devices) =>
          devices.length ? (
            devices.map((d) => (
              <section key={d.deviceId} className="panel">
                <h2>
                  {d.platform} · {d.deviceId.slice(0, 8)}
                </h2>
                <p>
                  {label(d.status)} · {label(d.availability)}
                </p>
                <p>
                  Last seen <Stamp s={d.lastSeenAt} /> · Sync sequence {d.lastSyncSequence}
                </p>
                {d.status === 'ACTIVE' && <RevokeDevice id={d.deviceId} />}
              </section>
            ))
          ) : (
            <p>No registered devices.</p>
          )
        }
      </Data>
    </>
  );
}
function Batch({ id }: { id: string }) {
  const { cursor, nav } = usePages();
  return (
    <Data<LifecycleReviewDto> path={pages('/cleanup-batches/' + id, cursor)}>
      {(batch) => (
        <section className="panel">
          <h2>
            {batch.reviewDate} · Device {batch.deviceId.slice(0, 8)}
          </h2>
          {batch.items.map((item) => (
            <p key={item.itemId}>
              Item {item.itemId.slice(0, 8)} · Expired <Stamp s={item.expiresAt} /> ·{' '}
              {label(item.availability)} · {item.byteSize ?? 'Unknown'} bytes
            </p>
          ))}
          {!batch.items.length && <p>Review changed. Refresh the list.</p>}
          {nav(batch.nextCursor)}
        </section>
      )}
    </Data>
  );
}
export function Review() {
  const { cursor, nav } = usePages();
  return (
    <>
      <h1>Cleanup review</h1>
      <section className="panel">
        <h2 className="text-[var(--review-warning)]">⚠ Cleanup disabled</h2>
        <strong>Review only · No files will change</strong>
        <p>
          Expiration opens a review. Android trash and restore are unavailable. Permissions and
          identity must be checked on the device. Acknowledgements alone leave the outcome
          uncertain.
        </p>
        <Link href="/dashboard">Manage Keep Forever in Library</Link>
      </section>
      <Data<LifecycleReviewListDto> path={pages('/cleanup-batches', cursor)}>
        {(data) => (
          <>
            {data.items.length ? (
              data.items.map((b) => <Batch key={b.batchId} id={b.batchId} />)
            ) : (
              <p>No open reviews.</p>
            )}
            {nav(data.nextCursor)}
          </>
        )}
      </Data>
    </>
  );
}
export function History() {
  return (
    <>
      <h1>History</h1>
      <p>
        Committed records describe server decisions. Delivery and acknowledgement do not prove a
        local operation succeeded.
      </p>
      <HistoryList audit />
      <HistoryList audit={false} />
    </>
  );
}
function HistoryList({ audit }: { audit: boolean }) {
  const { cursor, nav } = usePages();
  return (
    <>
      <h2>{audit ? 'Audit records' : 'Synchronized events'}</h2>
      <Data<HistoryPage> path={pages(audit ? '/history?source=audit' : '/history', cursor)}>
        {(data) => (
          <>
            {data.items.length ? (
              data.items.map((e) => (
                <section className="panel" key={e.id}>
                  <h3>
                    {label(e.event)} {e.outcome && ' · ' + label(e.outcome)}
                  </h3>
                  <Stamp s={e.recordedAt} />
                </section>
              ))
            ) : (
              <p>No records.</p>
            )}
            {nav(data.nextCursor)}
          </>
        )}
      </Data>
    </>
  );
}
