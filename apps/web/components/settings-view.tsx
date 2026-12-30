'use client';

import { useSession } from './session';
import Link from 'next/link';
import {
  IconChevronRight,
  IconClock,
  IconEyeOff,
  IconGlobe,
  IconLock,
  IconMoon,
  IconPalette,
  IconReplay,
  IconSun,
} from '@/components/icons';
import { GroupSection } from '@/components/page-primitives';
import {
  useUiPreferences,
  type WebAccentIntensity,
  type WebThemeMode,
} from '@/components/ui-preferences';

const THEME_MODES: { value: WebThemeMode; label: string }[] = [
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
  { value: 'system', label: 'System' },
];

const ACCENT_MODES: { value: WebAccentIntensity; label: string }[] = [
  { value: 'subtle', label: 'Subtle' },
  { value: 'balanced', label: 'Balanced' },
  { value: 'vivid', label: 'Vivid' },
];

function moveChoice(event: React.KeyboardEvent<HTMLButtonElement>) {
  const direction = ['ArrowRight', 'ArrowDown'].includes(event.key)
    ? 1
    : ['ArrowLeft', 'ArrowUp'].includes(event.key)
      ? -1
      : 0;
  if (!direction) return;
  const buttons = Array.from(event.currentTarget.parentElement!.querySelectorAll('button'));
  const next =
    buttons[(buttons.indexOf(event.currentTarget) + direction + buttons.length) % buttons.length];
  event.preventDefault();
  next?.focus();
  next?.click();
}

export function SettingsView() {
  const { zone, setZone, signOut } = useSession();
  const {
    themeMode,
    resolvedTheme,
    accent,
    reducedMotion,
    setThemeMode,
    setAccent,
    setReducedMotion,
    openOpening,
    announce,
  } = useUiPreferences();

  return (
    <div className="desktop-pair preferences max-w-2xl">
      <button onClick={() => void signOut()}>Sign out</button>
      <p>Appearance settings apply to this tab.</p>
      <GroupSection label="Appearance">
        <div className="m-rule-b flex min-h-[58px] flex-wrap items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-3">
            {resolvedTheme === 'dark' ? <IconMoon size={19} /> : <IconSun size={19} />}
            <span className="text-[14.5px] font-semibold text-[var(--ink)]">Theme</span>
          </div>
          <div className="flex items-center gap-4" role="radiogroup" aria-label="Theme">
            {THEME_MODES.map((m) => {
              const active = themeMode === m.value;
              return (
                <button
                  key={m.value}
                  type="button"
                  role="radio"
                  aria-checked={active}
                  tabIndex={active ? 0 : -1}
                  onKeyDown={moveChoice}
                  onClick={() => {
                    setThemeMode(m.value);
                    announce(`Theme set to ${m.label}`);
                  }}
                  className={`relative min-h-[44px] px-1 text-[13.5px] ${
                    active
                      ? 'font-bold text-[var(--ink)]'
                      : 'font-medium text-[var(--ink-meta)] hover:text-[var(--ink)]'
                  }`}
                >
                  {m.label}
                  {active && (
                    <span
                      aria-hidden="true"
                      className="absolute bottom-[6px] left-0 right-0 h-[2.5px] rounded-full bg-[var(--accent)]"
                    />
                  )}
                </button>
              );
            })}
          </div>
        </div>

        <div className="flex min-h-[58px] flex-wrap items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-3">
            <IconPalette size={19} />
            <span className="text-[14.5px] font-semibold text-[var(--ink)]">Yellow accent</span>
          </div>
          <div
            className="flex items-center gap-4"
            role="radiogroup"
            aria-label="Yellow accent intensity"
          >
            {ACCENT_MODES.map((a) => {
              const active = accent === a.value;
              return (
                <button
                  key={a.value}
                  type="button"
                  role="radio"
                  aria-checked={active}
                  tabIndex={active ? 0 : -1}
                  onKeyDown={moveChoice}
                  onClick={() => {
                    setAccent(a.value);
                    announce(`Yellow accent set to ${a.label}`);
                  }}
                  className={`relative min-h-[44px] px-1 text-[13.5px] ${
                    active
                      ? 'font-bold text-[var(--ink)]'
                      : 'font-medium text-[var(--ink-meta)] hover:text-[var(--ink)]'
                  }`}
                >
                  {a.label}
                  {active && (
                    <span
                      aria-hidden="true"
                      className="absolute bottom-[6px] left-0 right-0 h-[2.5px] rounded-full bg-[var(--accent)]"
                    />
                  )}
                </button>
              );
            })}
          </div>
        </div>
      </GroupSection>

      <GroupSection label="Privacy & motion">
        <div className="m-rule-b flex min-h-[58px] items-center justify-between gap-3 px-4 py-2">
          <div className="flex items-center gap-3">
            <IconEyeOff size={19} />
            <span>
              Media previews stay on your devices. Manage capture prompts in the Android app.
            </span>
          </div>
        </div>

        <div className="m-rule-b flex min-h-[58px] items-center justify-between gap-3 px-4 py-2">
          <div className="flex items-center gap-3">
            <IconClock size={19} />
            <label
              htmlFor="switch-reduce-motion"
              className="text-[14.5px] font-semibold text-[var(--ink)]"
            >
              Reduce motion
            </label>
          </div>
          <button
            id="switch-reduce-motion"
            type="button"
            role="switch"
            aria-checked={reducedMotion}
            onClick={() => setReducedMotion(!reducedMotion)}
            className="m-switch"
          />
        </div>

        <button
          type="button"
          onClick={openOpening}
          className="flex min-h-[58px] w-full items-center justify-between gap-3 px-4 py-2 text-left transition-colors hover:bg-[var(--module-pressed)]"
        >
          <span className="flex items-center gap-3">
            <IconReplay size={19} />
            <span className="text-[14.5px] font-semibold text-[var(--ink)]">Replay opening</span>
          </span>
          <IconChevronRight size={17} className="text-[var(--ink-meta)]" />
        </button>
      </GroupSection>

      <GroupSection label="Dates & cleanup">
        <div className="m-rule-b flex min-h-[58px] items-center justify-between gap-3 px-4 py-2">
          <span className="flex items-center gap-3">
            <IconGlobe size={19} />
            <span className="text-[14.5px] font-semibold text-[var(--ink)]">Timezone</span>
          </span>
          <label>
            Display times in
            <select value={zone} onChange={(e) => setZone(e.target.value)}>
              <option>UTC</option>
              {Intl.supportedValuesOf('timeZone').map((z) => (
                <option key={z}>{z}</option>
              ))}
            </select>
            Calendar dates remain in UTC.
          </label>
        </div>

        <div className="flex min-h-[58px] items-center justify-between gap-3 px-4 py-2">
          <span className="flex items-center gap-3">
            <IconLock size={19} />
            <span className="text-[14.5px] font-semibold text-[var(--ink)]">Cleanup execution</span>
          </span>
          <span className="text-[13px] font-semibold text-[var(--ink-meta)]">Off</span>
        </div>
      </GroupSection>

      <GroupSection label="Account & data">
        {[
          { href: '/devices', label: 'Devices and sync' },
          { href: '/security', label: 'Account & security' },
          { href: '/rules', label: 'Expiration rules' },
          { href: '/history', label: 'History' },
          { href: '/storage', label: 'Encrypted vault' },
          { href: '/account/delete', label: 'Export & delete account' },
        ].map(({ href, label }, idx, arr) => (
          <Link
            key={href}
            href={href}
            className={`flex min-h-[54px] items-center justify-between px-4 text-[14.5px] font-semibold text-[var(--ink)] no-underline transition-colors hover:bg-[var(--module-pressed)] ${
              idx < arr.length - 1 ? 'm-rule-b' : ''
            }`}
          >
            <span>{label}</span>
            <IconChevronRight size={17} className="text-[var(--ink-meta)]" />
          </Link>
        ))}
      </GroupSection>

      <p className="mt-6 px-1 text-[12.5px] leading-[1.5] text-[var(--ink-meta)]">
        Fonts: Figtree and Atkinson Hyperlegible Next (bundled locally under SIL Open Font License
        1.1; zero external font requests).
      </p>
    </div>
  );
}
