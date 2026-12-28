import { base } from './auth';
export async function request<T>(
  path: string,
  token: string,
  signal?: AbortSignal,
  version?: number | 'REMOVED' | 'LOST',
): Promise<T> {
  const response = await fetch(base + path, {
    cache: 'no-store',
    redirect: 'error',
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
    ...(signal ? { signal } : {}),
    headers: {
      Authorization: 'Bearer ' + token,
      ...(version
        ? { 'Idempotency-Key': crypto.randomUUID(), 'Content-Type': 'application/json' }
        : {}),
    },
    ...(version
      ? {
          method: 'POST',
          body: JSON.stringify(
            typeof version === 'number' ? { expectedVersion: version } : { reason: version },
          ),
        }
      : {}),
  });
  if (!response.ok) throw Error(String(response.status));
  return (await response.json()).data as T;
}
