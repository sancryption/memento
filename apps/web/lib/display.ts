import { z } from 'zod';
export const modes = [
  'Sign in',
  'Register',
  'Verify email',
  'Forgot password',
  'Reset password',
] as const;
export type Mode = (typeof modes)[number];
export function fields(mode: Mode) {
  return z.object({
    email:
      mode === 'Verify email' || mode === 'Reset password'
        ? z.string().optional()
        : z.email('Enter a valid email address.').max(320, 'String must contain at most 320 character(s)'),
    password:
      mode === 'Verify email' || mode === 'Forgot password'
        ? z.string().optional()
        : z
            .string()
            .min(mode === 'Sign in' ? 1 : 12, mode === 'Sign in'
              ? 'String must contain at least 1 character(s)'
              : 'String must contain at least 12 character(s)')
            .max(1024, 'String must contain at most 1024 character(s)'),
    token:
      mode === 'Verify email' || mode === 'Reset password'
        ? z.string().trim().length(43, 'Enter the 43-character code.')
        : z.string().optional(),
  });
}
export function label(value: string) {
  if (value === 'KEPT_FOREVER') return 'Keep Forever';
  if (value === 'AWAITING_USER_REVIEW') return 'Waiting for review';
  if (value === 'MISSING') return 'Missing on device';
  if (value === 'AVAILABLE') return 'On device';
  return value.slice(0, 1) + value.slice(1).toLowerCase().replaceAll('_', ' ');
}
export function dateOf(value: string, zone: string) {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: zone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date(value));
}
