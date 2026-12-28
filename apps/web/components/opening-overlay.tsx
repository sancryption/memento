'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { BrandLogoMark, IconChevronRight } from '@/components/icons';
import { useUiPreferences } from '@/components/ui-preferences';

export function OpeningOverlay() {
  const { openingOpen, openingKey, reducedMotion, closeOpening } = useUiPreferences();
  const skip = useRef<HTMLButtonElement>(null);
  const open = useRef<HTMLButtonElement>(null);
  const [exiting, setExiting] = useState(false);

  const dismiss = useCallback(() => {
    if (exiting) return;
    if (reducedMotion || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      closeOpening();
      return;
    }
    setExiting(true);
    window.setTimeout(() => {
      setExiting(false);
      closeOpening();
    }, 620);
  }, [exiting, reducedMotion, closeOpening]);

  useEffect(() => {
    if (!openingOpen) return;
    const previous = document.activeElement;
    skip.current?.focus({ preventScroll: true });
    return () => {
      if (previous instanceof HTMLElement) previous.focus({ preventScroll: true });
    };
  }, [openingOpen, openingKey]);

  useEffect(() => {
    if (!openingOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        dismiss();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
    };
  }, [openingOpen, dismiss]);

  if (!openingOpen) return null;

  return (
    <div
      key={openingKey}
      role="dialog"
      aria-modal="true"
      aria-label="Memento opening sequence"
      className={`opening-overlay ${exiting ? 'exiting' : ''}`}
    >
      <div
        className="opening-content"
        onKeyDown={(event) => {
          if (event.key !== 'Tab') return;
          event.preventDefault();
          (event.target === skip.current ? open : skip).current?.focus();
        }}
      >
        <div className="opening-blob" aria-hidden="true" />

        <button
          ref={skip}
          type="button"
          onClick={dismiss}
          className="opening-skip absolute z-10 min-h-[44px] rounded-full px-4 text-sm font-semibold text-[var(--ink)] hover:bg-[var(--module)]"
        >
          Skip
        </button>

        <div className="relative z-10 flex flex-col items-center text-center">
          <BrandLogoMark size={64} accentDot className="opening-logo mb-5 text-[var(--ink)]" />

          <div className="opening-mask">
            <p className="opening-tagline text-[15px] font-medium text-[var(--ink-secondary)]">
              Review before cleanup
            </p>
          </div>

          <div className="opening-mask">
            <p className="opening-wordmark font-heading mt-1 text-[clamp(38px,5vw,52px)] font-bold leading-[1.06] tracking-[-0.025em] text-[var(--ink)]">
              Memento
            </p>
          </div>

          <div className="opening-rule my-5" aria-hidden="true" />

          <p className="opening-sub text-[13px] text-[var(--ink-meta)]">
            Web · Metadata control plane
          </p>
        </div>

        <svg
          className="opening-wave"
          viewBox="0 0 1440 170"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          <path d="M0,48 C280,10 560,72 860,34 C1120,2 1300,14 1440,38 L1440,170 L0,170 Z" />
        </svg>

        <div className="opening-footer dark-chrome absolute bottom-8 left-6 right-6 z-10 mx-auto flex max-w-sm flex-col items-center gap-2.5">
          <button ref={open} type="button" onClick={dismiss} className="m-btn m-btn-accent w-full">
            <span>Open Library</span>
            <IconChevronRight size={17} />
          </button>
          <span className="text-[12px] text-[var(--chrome-dark-muted)]">
            Placeholder mark · Skippable
          </span>
        </div>
      </div>
    </div>
  );
}
