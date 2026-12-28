import type { Metadata } from 'next';
import localFont from 'next/font/local';
import type { ReactNode } from 'react';
import { Providers } from '@/components/providers';
import { SessionGate } from '@/components/session';
import './globals.css';

const figtree = localFont({
  src: [
    { path: './fonts/figtree_medium.woff2', weight: '500', style: 'normal' },
    { path: './fonts/figtree_semibold.woff2', weight: '600', style: 'normal' },
    { path: './fonts/figtree_bold.woff2', weight: '700', style: 'normal' },
  ],
  variable: '--font-figtree',
  display: 'swap',
});

const atkinson = localFont({
  src: [
    { path: './fonts/atkinson_hyperlegible_next_regular.woff2', weight: '400', style: 'normal' },
    { path: './fonts/atkinson_hyperlegible_next_medium.woff2', weight: '500', style: 'normal' },
    { path: './fonts/atkinson_hyperlegible_next_semibold.woff2', weight: '600', style: 'normal' },
    { path: './fonts/atkinson_hyperlegible_next_bold.woff2', weight: '700', style: 'normal' },
  ],
  variable: '--font-atkinson',
  display: 'swap',
});

export const metadata: Metadata = {
  title: 'Memento — Metadata Control Plane',
  description:
    'Synchronized metadata control plane for expiration schedules, cleanup reviews, and registered devices.',
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html
      lang="en"
      data-theme="light"
      data-accent="balanced"
      data-reduced-motion="false"
      className={`${figtree.variable} ${atkinson.variable}`}
    >
      <body className="min-h-screen antialiased">
        <Providers>
          <SessionGate>{children}</SessionGate>
        </Providers>
      </body>
    </html>
  );
}
