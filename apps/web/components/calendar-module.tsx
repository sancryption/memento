'use client';

import { useMemo, useState } from 'react';
import { IconAlertCircle, IconChevronLeft, IconChevronRight } from '@/components/icons';

const MONTHS = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
];

function toIso(year: number, month: number, day: number) {
  return `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

export function CalendarModule() {
  const today = useMemo(() => {
    const d = new Date();
    return { year: d.getFullYear(), month: d.getMonth(), day: d.getDate(), iso: toIso(d.getFullYear(), d.getMonth(), d.getDate()) };
  }, []);

  const [viewYear, setViewYear] = useState(today.year);
  const [viewMonth, setViewMonth] = useState(today.month);
  const [selectedIso, setSelectedIso] = useState(today.iso);

  const cells = useMemo(() => {
    const firstWeekday = (new Date(viewYear, viewMonth, 1).getDay() + 6) % 7;
    const daysInMonth = new Date(viewYear, viewMonth + 1, 0).getDate();
    const arr: (number | null)[] = Array(firstWeekday).fill(null);
    for (let d = 1; d <= daysInMonth; d += 1) arr.push(d);
    return arr;
  }, [viewYear, viewMonth]);

  const selectedHeading = useMemo(() => {
    if (selectedIso === today.iso) return 'Today';
    const parts = selectedIso.split('-').map(Number);
    const y = parts[0] ?? today.year;
    const m = parts[1] ?? today.month + 1;
    const d = parts[2] ?? today.day;
    const tomorrow = new Date(today.year, today.month, today.day + 1);
    if (selectedIso === toIso(tomorrow.getFullYear(), tomorrow.getMonth(), tomorrow.getDate())) {
      return 'Tomorrow';
    }
    return `${d} ${MONTHS[m - 1] ?? ''} ${y}`;
  }, [selectedIso, today]);

  const prevMonth = () => {
    if (viewMonth === 0) {
      setViewMonth(11);
      setViewYear((y) => y - 1);
    } else {
      setViewMonth((m) => m - 1);
    }
  };

  const nextMonth = () => {
    if (viewMonth === 11) {
      setViewMonth(0);
      setViewYear((y) => y + 1);
    } else {
      setViewMonth((m) => m + 1);
    }
  };

  return (
    <div className="space-y-6">
      {/* 1. Soft-greige calendar module */}
      <section className="m-module-xl p-4 sm:p-5" aria-label="Expiration calendar">
        <div className="mb-3 flex items-center justify-between px-1">
          <h2 className="font-heading text-[18px] font-bold tracking-[-0.015em] text-[var(--ink)]">
            {MONTHS[viewMonth]} {viewYear}
          </h2>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={prevMonth}
              aria-label="Previous month"
              className="m-round-btn m-round-btn-subtle"
            >
              <IconChevronLeft size={17} />
            </button>
            <button
              type="button"
              onClick={nextMonth}
              aria-label="Next month"
              className="m-round-btn m-round-btn-subtle"
            >
              <IconChevronRight size={17} />
            </button>
          </div>
        </div>

        <div className="mb-1 grid grid-cols-7" aria-hidden="true">
          {['M', 'T', 'W', 'T', 'F', 'S', 'S'].map((d, idx) => (
            <span
              key={`${d}-${idx}`}
              className="py-1 text-center text-[12px] font-medium text-[var(--ink-meta)]"
            >
              {d}
            </span>
          ))}
        </div>

        <div className="grid grid-cols-7 gap-y-1" role="grid" aria-label={`${MONTHS[viewMonth]} ${viewYear}`}>
          {cells.map((day, idx) => {
            if (!day) return <div key={`empty-${idx}`} aria-hidden="true" />;
            const iso = toIso(viewYear, viewMonth, day);
            const isSelected = iso === selectedIso;
            const isToday = iso === today.iso;
            return (
              <button
                key={iso}
                type="button"
                onClick={() => setSelectedIso(iso)}
                aria-pressed={isSelected}
                aria-label={`${day} ${MONTHS[viewMonth]}${isToday ? ', today' : ''}, nothing scheduled`}
                className="flex min-h-[46px] flex-col items-center justify-center rounded-[12px] transition-colors hover:bg-[var(--module-pressed)]"
              >
                <span
                  className={`inline-flex h-[34px] w-[34px] items-center justify-center rounded-full text-[13.5px] tabular-nums ${
                    isSelected
                      ? 'bg-[var(--accent)] font-bold text-[var(--accent-ink)]'
                      : isToday
                        ? 'font-bold text-[var(--ink)] underline decoration-[1.5px] underline-offset-4'
                        : 'font-medium text-[var(--ink-quiet)]'
                  }`}
                >
                  {day}
                </span>
              </button>
            );
          })}
        </div>

        {/* 2. Legend */}
        <div className="m-rule-t mt-3 grid grid-cols-2 gap-x-4 gap-y-2.5 px-2 pt-3 text-[12.5px] text-[var(--ink-meta)] sm:grid-cols-4">
          <span className="inline-flex items-center gap-2">
            <span className="h-[10px] w-[10px] rounded-full bg-[var(--accent)]" aria-hidden="true" />
            <span>Selected</span>
          </span>
          <span className="inline-flex items-center gap-2">
            <span className="h-[1.5px] w-[12px] bg-[var(--ink)]" aria-hidden="true" />
            <span>Today</span>
          </span>
          <span className="inline-flex items-center gap-2">
            <span className="h-[6px] w-[6px] rounded-full bg-[var(--accent-dot)]" aria-hidden="true" />
            <span>Scheduled</span>
          </span>
          <span className="inline-flex items-center gap-2">
            <IconAlertCircle size={13} className="text-[var(--review-warning)]" />
            <span>Review required</span>
          </span>
        </div>
      </section>

      {/* 3. Date heading and count */}
      <div className="flex items-baseline justify-between gap-4 px-1">
        <h2 className="font-heading text-[18px] font-semibold tracking-[-0.015em] text-[var(--ink)]">
          {selectedHeading}
        </h2>
        <span className="text-[13px] text-[var(--ink-meta)] tabular-nums">Nothing scheduled</span>
      </div>

      {/* 4. Honest horizontal empty state */}
      <section className="m-module px-5 py-6 text-center">
        <p className="font-heading text-[16px] font-semibold text-[var(--ink)]">Nothing scheduled</p>
        <p className="mt-1 text-[13.5px] text-[var(--ink-meta)]">
          No synchronized backend metadata is connected yet. Dates are virtual projections only; files stay in their original device folders.
        </p>
      </section>
    </div>
  );
}
