'use client';

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';

export type WebThemeMode = 'light' | 'dark' | 'system';
export type WebAccentIntensity = 'subtle' | 'balanced' | 'vivid';

interface UiPreferencesContextValue {
  themeMode: WebThemeMode;
  resolvedTheme: 'light' | 'dark';
  accent: WebAccentIntensity;
  reducedMotion: boolean;
  hideThumbnails: boolean;
  openingOpen: boolean;
  openingKey: number;
  toastMessage: string | null;
  setThemeMode: (mode: WebThemeMode) => void;
  toggleTheme: () => void;
  setAccent: (accent: WebAccentIntensity) => void;
  setReducedMotion: (val: boolean) => void;
  setHideThumbnails: (val: boolean) => void;
  openOpening: () => void;
  closeOpening: () => void;
  announce: (msg: string) => void;
}

const UiPreferencesContext = createContext<UiPreferencesContextValue | null>(null);

export function UiPreferencesProvider({ children }: { children: ReactNode }) {
  const [themeMode, setThemeMode] = useState<WebThemeMode>('light');
  const [systemDark, setSystemDark] = useState(false);
  const [accent, setAccent] = useState<WebAccentIntensity>('balanced');
  const [reducedMotion, setReducedMotion] = useState(false);
  const [hideThumbnails, setHideThumbnails] = useState(false);
  const [openingOpen, setOpeningOpen] = useState(false);
  const [openingKey, setOpeningKey] = useState(0);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    setSystemDark(mq.matches);
    const listener = (e: MediaQueryListEvent) => setSystemDark(e.matches);
    mq.addEventListener('change', listener);
    return () => mq.removeEventListener('change', listener);
  }, []);

  const resolvedTheme: 'light' | 'dark' =
    themeMode === 'system' ? (systemDark ? 'dark' : 'light') : themeMode;

  useEffect(() => {
    const root = document.documentElement;
    root.dataset.theme = resolvedTheme;
    root.dataset.accent = accent;
    root.dataset.reducedMotion = String(reducedMotion);
  }, [resolvedTheme, accent, reducedMotion]);

  const toggleTheme = useCallback(() => {
    setThemeMode((prev) => {
      const current = prev === 'system' ? (systemDark ? 'dark' : 'light') : prev;
      return current === 'dark' ? 'light' : 'dark';
    });
  }, [systemDark]);

  const openOpening = useCallback(() => {
    setOpeningKey((k) => k + 1);
    setOpeningOpen(true);
  }, []);

  const closeOpening = useCallback(() => {
    setOpeningOpen(false);
  }, []);

  const announce = useCallback((msg: string) => {
    setToastMessage(msg);
  }, []);

  useEffect(() => {
    if (!toastMessage) return;
    const t = window.setTimeout(() => setToastMessage(null), 2600);
    return () => window.clearTimeout(t);
  }, [toastMessage]);

  const value = useMemo(
    () => ({
      themeMode,
      resolvedTheme,
      accent,
      reducedMotion,
      hideThumbnails,
      openingOpen,
      openingKey,
      toastMessage,
      setThemeMode,
      toggleTheme,
      setAccent,
      setReducedMotion,
      setHideThumbnails,
      openOpening,
      closeOpening,
      announce,
    }),
    [
      themeMode,
      resolvedTheme,
      accent,
      reducedMotion,
      hideThumbnails,
      openingOpen,
      openingKey,
      toastMessage,
      toggleTheme,
      openOpening,
      closeOpening,
      announce,
    ],
  );

  return (
    <UiPreferencesContext.Provider value={value}>{children}</UiPreferencesContext.Provider>
  );
}

export function useUiPreferences() {
  const ctx = useContext(UiPreferencesContext);
  if (!ctx) {
    throw new Error('useUiPreferences must be used within UiPreferencesProvider');
  }
  return ctx;
}
