'use client';

import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useEffect, useState, type ReactNode } from 'react';
import {
  IconDevices,
  IconLibrary,
  IconMoon,
  IconReplay,
  IconReview,
  IconSettings,
  IconSun,
  IconTimeline,
} from '@/components/icons';
import { OpeningOverlay } from '@/components/opening-overlay';
import { useUiPreferences } from '@/components/ui-preferences';

const NAV_ITEMS = [
  { href: '/dashboard', label: 'Library', Icon: IconLibrary },
  { href: '/calendar', label: 'Timeline', Icon: IconTimeline },
  { href: '/cleanup', label: 'Review', Icon: IconReview },
  { href: '/devices', label: 'Devices', Icon: IconDevices },
  { href: '/settings', label: 'Settings', Icon: IconSettings },
];

export function AppShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const { resolvedTheme, toggleTheme, openOpening, toastMessage } = useUiPreferences();
  const [scrolled, setScrolled] = useState(false);

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  return (
    <div className="flex min-h-screen flex-col bg-[var(--canvas)] text-[var(--ink)]">
      <a href="#main-content" className="skip-link">
        Skip to content
      </a>

      {/* Sticky desktop & compact top header */}
      <header
        className={`sticky top-0 z-40 h-[72px] w-full bg-[var(--canvas)] transition-[border-color] duration-150 ${
          scrolled ? 'border-b border-[var(--rule)]' : 'border-b border-transparent'
        }`}
      >
        <div className="mx-auto flex h-full max-w-[1160px] items-center justify-between gap-4 px-5 md:px-8">
          <Link
            href="/"
            className="font-heading text-[20px] font-bold tracking-[-0.02em] text-[var(--ink)] no-underline"
          >
            Memento
          </Link>

          <nav aria-label="Primary navigation" className="hidden items-center gap-6 md:flex">
            {NAV_ITEMS.map(({ href, label }) => {
              const isActive = pathname === href || pathname?.startsWith(`${href}/`);
              return (
                <Link
                  key={href}
                  href={href}
                  aria-current={isActive ? 'page' : undefined}
                  className={`relative inline-flex min-h-[44px] items-center text-[14px] no-underline transition-colors ${
                    isActive
                      ? 'font-semibold text-[var(--ink)]'
                      : 'font-medium text-[var(--ink-meta)] hover:text-[var(--ink)]'
                  }`}
                >
                  <span>{label}</span>
                  {isActive && (
                    <span
                      aria-hidden="true"
                      className="absolute bottom-[6px] left-0 right-0 h-[2.5px] rounded-full bg-[var(--accent)]"
                    />
                  )}
                </Link>
              );
            })}
          </nav>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={openOpening}
              aria-label="Replay opening sequence"
              title="Replay opening"
              className="m-round-btn"
            >
              <IconReplay size={18} />
            </button>
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={resolvedTheme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}
              title={resolvedTheme === 'dark' ? 'Light theme' : 'Dark theme'}
              className="m-round-btn"
            >
              {resolvedTheme === 'dark' ? <IconSun size={18} /> : <IconMoon size={18} />}
            </button>
          </div>
        </div>
      </header>

      {/* Main page content */}
      <main
        id="main-content"
        tabIndex={-1}
        className="mx-auto w-full max-w-[1160px] flex-1 px-5 pb-28 pt-6 md:px-8 md:pb-16 md:pt-8"
      >
        {children}
      </main>

      {/* Quiet metadata-only footer */}
      <footer className="hidden border-t border-[var(--rule)] md:block">
        <div className="mx-auto flex max-w-[1160px] flex-wrap items-center justify-between gap-3 px-8 py-5 text-[12.5px] text-[var(--ink-meta)]">
          <span>Memento · Metadata control plane</span>
          <span>No local filesystem access · Cleanup disabled · No files will change</span>
        </div>
      </footer>

      {/* Floating charcoal pill dock on compact mobile viewports */}
      <nav
        aria-label="Mobile navigation"
        className="m-dock dark-chrome fixed bottom-4 left-4 right-4 z-50 flex h-[64px] items-center justify-between rounded-full px-2 md:hidden"
      >
        {NAV_ITEMS.map(({ href, label, Icon }) => {
          const isActive = pathname === href || pathname?.startsWith(`${href}/`);
          return (
            <Link
              key={href}
              href={href}
              aria-current={isActive ? 'page' : undefined}
              aria-label={label}
              className={`flex h-[52px] min-w-[48px] flex-1 flex-col items-center justify-center gap-0.5 rounded-full no-underline transition-colors ${
                isActive ? 'text-[var(--accent-on-dark)]' : 'text-[var(--chrome-dark-muted)]'
              }`}
            >
              <span
                className={`flex h-[28px] w-[34px] items-center justify-center rounded-full ${
                  isActive ? 'bg-[var(--accent)] text-[var(--accent-ink)]' : ''
                }`}
              >
                <Icon size={18} />
              </span>
              <span className={`text-[11px] leading-none ${isActive ? 'font-semibold' : 'font-medium'}`}>
                {label}
              </span>
            </Link>
          );
        })}
      </nav>

      {/* Live region toast */}
      {toastMessage && (
        <div
          role="status"
          aria-live="polite"
          className="m-dock fixed bottom-[92px] left-5 right-5 z-50 mx-auto max-w-md rounded-[14px] border border-white/10 px-4 py-3 text-center text-[13px] font-semibold text-[var(--chrome-dark-ink)] md:bottom-6"
        >
          {toastMessage}
        </div>
      )}

      <OpeningOverlay />
    </div>
  );
}
