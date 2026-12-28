import { MementoAuthClient } from '../../../packages/generated-clients/typescript';
import { getWebEnv } from './env';


export const base = getWebEnv().NEXT_PUBLIC_API_BASE_URL;
export const auth = new MementoAuthClient(base, (url, init) =>
  fetch(url, { ...init, cache: 'no-store', redirect: 'error', referrerPolicy: 'no-referrer' }),
);
export function serializeSession<T>(work: () => Promise<T>) {
  return navigator.locks ? navigator.locks.request('memento-session', work) : work();
}
