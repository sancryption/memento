import type { SVGProps } from 'react';

type IconProps = SVGProps<SVGSVGElement> & { size?: number };

function LineIcon({ size = 19, children, className = '', ...props }: IconProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.65}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className={className}
      {...props}
    >
      {children}
    </svg>
  );
}

export function BrandLogoMark({
  size = 64,
  className = '',
  accentDot = false,
}: {
  size?: number;
  className?: string;
  accentDot?: boolean;
}) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 64 64"
      fill="none"
      role="img"
      aria-label="Memento logo (temporary placeholder)"
      className={className}
    >
      <rect
        className="logo-stroke-1"
        x={8}
        y={8}
        width={48}
        height={48}
        rx={14}
        stroke="currentColor"
        strokeWidth={2}
        pathLength={100}
      />
      <path
        className="logo-stroke-2"
        d="M32 18A14 14 0 1 1 18 32"
        stroke="currentColor"
        strokeWidth={2}
        strokeLinecap="round"
        pathLength={100}
      />
      <circle
        className="logo-dot"
        cx={32}
        cy={32}
        r={2.8}
        fill={accentDot ? 'var(--accent)' : 'currentColor'}
      />
    </svg>
  );
}

export function IconLibrary(props: IconProps) {
  return (
    <LineIcon {...props}>
      <rect x="3.5" y="3.5" width="7" height="7" rx="2" />
      <rect x="13.5" y="3.5" width="7" height="7" rx="2" />
      <rect x="3.5" y="13.5" width="7" height="7" rx="2" />
      <rect x="13.5" y="13.5" width="7" height="7" rx="2" />
    </LineIcon>
  );
}

export function IconTimeline(props: IconProps) {
  return (
    <LineIcon {...props}>
      <rect x="3.5" y="5.5" width="17" height="15" rx="3" />
      <path d="M8 3v4M16 3v4M3.5 10.5h17" />
    </LineIcon>
  );
}

export function IconReview(props: IconProps) {
  return (
    <LineIcon {...props}>
      <rect x="4" y="4" width="16" height="16" rx="4" />
      <path d="M8.5 12.2l2.3 2.3 4.8-5" />
    </LineIcon>
  );
}

export function IconDevices(props: IconProps) {
  return (
    <LineIcon {...props}>
      <rect x="6.5" y="3" width="11" height="18" rx="2.5" />
      <path d="M10.5 17.5h3" />
    </LineIcon>
  );
}

export function IconSettings(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M4 7h16M4 12h16M4 17h16" />
      <circle cx="9" cy="7" r="1.9" fill="currentColor" stroke="none" />
      <circle cx="15" cy="12" r="1.9" fill="currentColor" stroke="none" />
      <circle cx="10.5" cy="17" r="1.9" fill="currentColor" stroke="none" />
    </LineIcon>
  );
}

export function IconSearch(props: IconProps) {
  return (
    <LineIcon {...props}>
      <circle cx="11" cy="11" r="6.5" />
      <path d="M16 16l4 4" />
    </LineIcon>
  );
}

export function IconLock(props: IconProps) {
  return (
    <LineIcon {...props}>
      <rect x="5.5" y="10.5" width="13" height="9.5" rx="2.5" />
      <path d="M8.5 10.5V7.8a3.5 3.5 0 0 1 7 0v2.7" />
    </LineIcon>
  );
}

export function IconShield(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M12 3l7.5 3v5.5c0 4.6-3.1 8-7.5 9.5-4.4-1.5-7.5-4.9-7.5-9.5V6L12 3z" />
      <path d="M9 12.2l2 2 4-4.2" />
    </LineIcon>
  );
}

export function IconClock(props: IconProps) {
  return (
    <LineIcon {...props}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M12 7.5V12l3 2" />
    </LineIcon>
  );
}

export function IconSync(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M20 7v5h-5" />
      <path d="M4 17v-5h5" />
      <path d="M6.4 9A7 7 0 0 1 18 7l2 5M17.6 15A7 7 0 0 1 6 17l-2-5" />
    </LineIcon>
  );
}

export function IconAlertCircle(props: IconProps) {
  return (
    <LineIcon strokeWidth={2} {...props}>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7.4v5.8" />
      <circle cx="12" cy="16.4" r="1.05" fill="currentColor" stroke="none" />
    </LineIcon>
  );
}

export function IconChevronLeft(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M14.5 6l-6 6 6 6" />
    </LineIcon>
  );
}

export function IconChevronRight(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M9.5 6l6 6-6 6" />
    </LineIcon>
  );
}

export function IconMoon(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M20 14.5A8.2 8.2 0 1 1 9.5 4a6.4 6.4 0 0 0 10.5 10.5z" />
    </LineIcon>
  );
}

export function IconSun(props: IconProps) {
  return (
    <LineIcon {...props}>
      <circle cx="12" cy="12" r="4" />
      <path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4" />
    </LineIcon>
  );
}

export function IconEyeOff(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M3.5 3.5l17 17" />
      <path d="M10.5 10.6a2.3 2.3 0 0 0 3 3" />
      <path d="M6.6 6.8A10.7 10.7 0 0 0 2.5 12c1.8 3.6 5.3 6 9.5 6 1.8 0 3.5-.4 5-1.2M14.3 6.3A10.7 10.7 0 0 1 21.5 12a11.3 11.3 0 0 1-2.5 3.3" />
    </LineIcon>
  );
}

export function IconReplay(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M4.5 12a7.5 7.5 0 1 1 2.2 5.3" />
      <path d="M4.5 7v5h5" />
    </LineIcon>
  );
}

export function IconGlobe(props: IconProps) {
  return (
    <LineIcon {...props}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M3.5 12h17M12 3.5c2.6 2.5 3.8 5.5 3.8 8.5s-1.2 6-3.8 8.5c-2.6-2.5-3.8-5.5-3.8-8.5s1.2-6 3.8-8.5z" />
    </LineIcon>
  );
}

export function IconPalette(props: IconProps) {
  return (
    <LineIcon {...props}>
      <circle cx="12" cy="12" r="8" />
      <path d="M12 4a8 8 0 0 1 0 16" />
    </LineIcon>
  );
}

export function IconWifiOff(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M3.5 3.5l17 17" />
      <path d="M16.7 11.1A11 11 0 0 1 21 13M3 10.6a14 14 0 0 1 5.6-3.3M11.6 6.8a14 14 0 0 1 9.4 3.8M6.5 14.3a8.5 8.5 0 0 1 4.8-1.9M9.5 17.5a4 4 0 0 1 5 0" />
    </LineIcon>
  );
}

export function IconCheck(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M5 12.5l4.2 4.2L19 7" />
    </LineIcon>
  );
}

export function IconPlus(props: IconProps) {
  return (
    <LineIcon {...props}>
      <path d="M12 6v12M6 12h12" />
    </LineIcon>
  );
}
