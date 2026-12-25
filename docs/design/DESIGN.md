# Memento — Unified Production Design System (`DESIGN.md`)

**Status:** **OWNER APPROVED — Authoritative Specification (v1.0.0)**  
**Approved Date:** 2026-12-25  
**Visual System:** **Balanced Synthesis (`Synth`)**, **Typography Option 4**  
**Machine-readable tokens:** [design-tokens.json](./design-tokens.json) · [motion-tokens.json](./motion-tokens.json)  
**Temporary Logo Status:** **Pending future owner replacement** (non-blocking for UI implementation — see §A.4 & §G.2).

> **Precedence:** This document is the single authoritative human-readable visual and motion specification for Memento across **Windows 11 (WPF / .NET 10)**, **Android 13+ (Kotlin / Jetpack Compose)**, and **Web (Next.js App Router / React / Tailwind CSS)**. Technical behavior, privacy, security, tenant isolation, and file-operation safety remain governed by [AGENTS.md](../../AGENTS.md) and the approved architecture docs.

---

## A. Design Identity

### A.1 Visual Philosophy
Memento is a **calm, editorial, media-first temporary-media lifecycle manager** defined by:
- **Functional interface restraint:** luminous warm-paper surfaces (`Warm Paper`), quiet obsidian dark mode (`Quiet Obsidian`), sticky 3-zone top navigation, media-first unboxed galleries, an animated collection index with inline thumbnail previews, and crisp optical blur-to-focus preview transitions.
- **Editorial hierarchy and opening choreography:** high-contrast serif display page titles, architectural hairline dividers, rounded-top inverted `#000000` Cleanup Review bands, and an editorial opening sequence with animated stroke drawing, masked typography reveals, an expanding hairline rule, and a vertical curtain transition.

### A.2 Brand Personality
Sophisticated · Calm · Personal · Intentional · Editorial · Tactile · Honest · Restrained.  
Memento must **never** feel like a generic SaaS admin dashboard, a neon "AI cleaner," or a cloud-storage upsell console.

### A.3 Editorial Composition & Media-First Hierarchy
- **Media dominates; chrome recedes.** No bordered card boxes wrapped around every thumbnail.
- **Hierarchy via scale, serif/sans contrast, negative space, and 1px hairline rules** — never via rainbow status pills, decorative chips, or heavy drop shadows.
- **Monochrome structural discipline.** Color appears *only* as a tiny `6px` dot, subtle text accent, or explicit destructive/safety cue when lifecycle meaning requires it.

### A.4 Temporary Logo & Pending Replacement Rule
The monochrome aperture/frame mark currently rendered in the opening sequence and app shell is a **temporary placeholder**.
- **Do not** treat its exact geometry as Memento's permanent logo.
- **Do not** hardcode its SVG path count or coordinates into opening-screen layout or unrelated components.
- Replacement by the owner is tracked as a non-blocking branding decision and isolated behind the replaceable asset contract in **§G.2**.

---

## B. Typography (Approved Option 4 — 100% SIL OFL-1.1)

| Role | Font Family | Weights | License | Local Bundling Source |
| :--- | :--- | :--- | :--- | :--- |
| **Editorial Headings** | **`DM Serif Display`** | `400` (Regular, Italic) | SIL Open Font License 1.1 | Google Fonts / self-hosted `.woff2` (Web) & `.ttf` (WPF/Android) |
| **Primary App UI** | **`Instrument Sans`** | `400`, `500`, `600` | SIL Open Font License 1.1 | Google Fonts / self-hosted `.woff2` (Web) & `.ttf` (WPF/Android) |
| **Technical Metadata** | **`IBM Plex Mono`** | `400`, `500` (`tabular-nums`) | SIL Open Font License 1.1 | Google Fonts / self-hosted `.woff2` (Web) & `.ttf` (WPF/Android) |

**Fallbacks:**
- Display: `Georgia, "Times New Roman", serif`
- Sans: `"Segoe UI", "Roboto", system-ui, sans-serif`
- Mono: `"Cascadia Mono", "Roboto Mono", ui-monospace, monospace`

**Usage Rules:**
- Use **`DM Serif Display`** *exclusively* for prominent page headings (`Your library, quietly ordered.`), opening eyebrow (`Keep what matters.`), modal/preview titles, Calendar month heading, and inverted-band headings.
- Use **`Instrument Sans`** for navigation, header wordmark (`MEMENTO`), monumental index rows, body text, buttons, inputs, labels, gallery titles, settings, dialogs, and functional UI.
- Use **`IBM Plex Mono`** with `font-variant-numeric: tabular-nums` selectively for dates, UTC instants, countdowns, file sizes, item counts, version numbers, and device/operation IDs.
- **Production offline rule:** Bundle `.woff2`/`.ttf` font files plus their `OFL.txt` license notices locally inside each client. **Zero runtime external CDN font requests.**

### Approved Type Scale (Synchronized with `design-tokens.json`)

| Token | Family | Size | Weight | Line Height | Tracking |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openingWordmark` | `Instrument Sans` | `clamp(54px, 10vw, 118px)` | `600` | `0.94` | `-0.045em` |
| `openingEyebrow` | `DM Serif Display` | `clamp(22px, 3vw, 32px)` | `400` | `1.05` | `-0.02em` |
| `pageHeroTitle` | `DM Serif Display` | `clamp(46px, 6.5vw, 78px)` | `400` | `0.98` | `-0.02em` |
| `pageTitle` | `DM Serif Display` | `clamp(44px, 6vw, 68px)` | `400` | `1.00` | `-0.02em` |
| `invertedBandTitle` | `DM Serif Display` | `clamp(38px, 5vw, 60px)` | `400` | `1.02` | `-0.02em` |
| `indexRow` | `Instrument Sans` | `clamp(30px, 4.4vw, 52px)` | `500` | `1.06` | `-0.035em` |
| `modalTitle` | `DM Serif Display` | `32px` | `400` | `1.05` | `-0.02em` |
| `headerWordmark` | `Instrument Sans` | `16px` (`uppercase`) | `600` | `1.00` | `0.14em` |
| `bodyLarge` | `Instrument Sans` | `16px` | `400` | `1.50` | `-0.015em` |
| `bodyBase` | `Instrument Sans` | `14.5px` | `400` | `1.46` | `-0.015em` |
| `navLink` | `Instrument Sans` | `14px` | `500` | `1.30` | `-0.015em` |
| `button` | `Instrument Sans` | `13.5px` | `500` | `1.20` | `-0.01em` |
| `galleryTitle` | `Instrument Sans` | `13.5px` | `500` | `1.30` | `-0.01em` |
| `metadataMono` | `IBM Plex Mono` | `12px` | `400` | `1.35` | `-0.01em` |
| `metadataMonoSmall` | `IBM Plex Mono` | `11px` | `400` | `1.30` | `-0.01em` |

---

## C. Colour System (Exact Approved v2 Values)

### Warm Paper (Light — Default) & Quiet Obsidian (Dark)

| Token | Light (`Warm Paper`) | Dark (`Quiet Obsidian`) | Role |
| :--- | :--- | :--- | :--- |
| `canvas` | `#F7F5F3` | `#141414` | Primary page canvas |
| `surface` | `#FFFFFF` | `#1C1B1B` | Modals, preview inspector, elevated panels |
| `surfaceAlt` | `#F2F1F0` | `#262524` | Media placeholders, subtle hover bands |
| `surfaceHover` | `#EAE8E5` | `#302E2D` | Interactive hover wash |
| `ink` | `#0D0D0D` | `#F5F3F0` | Primary text, active index rows, solid primary controls |
| `inkPure` | `#000000` | `#FFFFFF` | Polarity emphasis |
| `inkSecondary` | `#5C5857` | `#B8B4B1` | Secondary prose, inactive nav links |
| `inkMuted` | `#7C7876` | `#8E8A87` | Captions, mono metadata |
| `inkFaded` | `#D0CDCB` | `#3A3837` | Inactive monumental index rows |
| `inkInverse` | `#FFFFFF` | `#0D0D0D` | Text on inverted surfaces/buttons |
| `rule` | `rgba(13, 13, 13, 0.12)` | `rgba(245, 243, 240, 0.14)` | Primary 1px hairline dividers |
| `ruleStrong` | `rgba(13, 13, 13, 0.28)` | `rgba(245, 243, 240, 0.32)` | Active underlines, button/focus dividers |
| `scrim` | `rgba(13, 13, 13, 0.56)` | `rgba(0, 0, 0, 0.72)` | Lightbox/dialog backdrop |

**Inverted Cleanup Band (Both Themes):** Background `#000000`, Heading `#FFFFFF`, Body `#C8C4C2`, Safety note `#A8A4A1`, Action pill `#FFFFFF` / `#0D0D0D`.

### Restrained Semantic Safety Accents (Dot / Text / Icon Only — Never Rainbow Pills)

| Semantic Role | Light | Dark | Memento Meaning |
| :--- | :--- | :--- | :--- |
| `attention` | `#A84110` | `#F49A6E` | `EXPIRED` / eligible for review |
| `warning` | `#8A4D00` | `#F2B64E` | `EXPIRING_SOON` (≤ 24h), `UNCERTAIN` result |
| `danger` | `#B42318` | `#F97F76` | `FAILED`, permanent-delete re-auth |
| `protected` | `#2B3A42` | `#B8C7D1` | `KEPT_FOREVER` / system-protected |
| `success` | `#0A6E3D` | `#47D691` | Verified receipt only (Trash/Restore success) |
| `info` | `#1B3CCB` | `#8EA8FF` | In-progress operation |
| `muted` | `#5C5857` | `#8E8A87` | `ACTIVE` scheduled, `MISSING`, `WAITING_FOR_PLATFORM_APPROVAL`, disabled |

*WCAG note:* `inkMuted` (`#7C7876` on `#F7F5F3` is ~`4.06:1`). For small normal body/metadata text requiring strict **WCAG 2.2 AA (`≥ 4.5:1`)**, implementation must use `inkSecondary` (`#5C5857`, `6.46:1`) or darken muted text to `≤ #6E6A69` (`≥ 4.9:1`), reserving `#7C7876` only for decorative/large text or placeholder states.

---

## D. Layout & Spatial System (Concept C — Balanced Synthesis)

- **Sticky 3-Zone Top Header (`76px`, `padding: 0 32px` desktop / `0 18px` mobile):**
  - Left: Minimal text navigation links (`Library`, `Timeline`, `Review`, `Devices`, `Settings`) with bottom-border active indicator.
  - Center: Uppercase tracked wordmark **`MEMENTO`** (`16px`, `600`, `0.14em`). Hidden below `680px`.
  - Right: Quiet text action (`Light`/`Dark` theme toggle, profile/search icon).
  - Transparent over canvas at scroll `y=0`; hairline bottom border fades in on scroll (`y > 12px`) with `backdrop-filter: blur(12px)`.
- **Content Container:** `max-width: 1400px`, centered, `padding: 48px 36px 140px` (`28px 18px 130px` on mobile).
- **Monumental Collection Index:** Stacked full-width filter rows (`All`, `Review Queue`, `Expiring Soon`, `This Week`, `Kept Forever`). Active row renders in `ink` with an inline rounded square thumbnail (`56×44px`, `8px` radius) and `IBM Plex Mono` count; inactive rows recede to `inkFaded`.
- **Unboxed Media Gallery Grid:** `grid-template-columns: repeat(auto-fill, minmax(240px, 1fr))`, `gap: 28px 20px`. Supports natural visual cadence mixing `4:3` standard and `4:5` editorial tall frames. Each item sits unboxed with `10px` rounded corners and a single subtle caption row beneath (`title` left + `6px` dot & mono expiry right).
- **Inline Hairline Search Row:** Borderless search input aligned left above the gallery, separated from the grid solely by a `1px` bottom `rule`, with quiet mono count/hint on the right.
- **Inverted Rounded-Top Review Band:** Full-width `#000000` surface with `32px 32px 0 0` corners (`24px` mobile), `padding: 64px 48px 72px`, housing `DM Serif Display` headline, calm explanation, single inverted white pill button, and quiet mono safety note.
- **Breakpoints:** Mobile `≤ 680px`, Tablet `681–960px`, Desktop `961–1280px`, Wide `≥ 1281px`.

---

## E. Component System

Every component inherits the monochrome editorial aesthetic, zero decorative pill clutter, hairline dividers, and full keyboard/screen-reader states (`default`, `hover`, `focused`, `selected`, `disabled`, `loading`):

- **Navigation:** Sticky 3-zone header (desktop/tablet) + compact top bar / bottom tab strip (≤ 5 destinations on Android/narrow mobile).
- **Search & Filters:** Inline hairline search row + monumental fading index rows (plus quiet text tabs/underlines where space is tight).
- **Buttons:** Solid monochrome pill (`999px`, `44px` primary height) reserved for key primary/inverted actions; underlined text buttons (`border-bottom: 1px solid ruleStrong`) for secondary inline actions. Destructive permanent-delete buttons use `#B42318` (light) / `#E55A4E` (dark) with explicit text.
- **Inputs & Dropdowns:** Clean `1px` hairline bottom-border or subtle `6px` radius `ruleStrong` outline; visible label above; inline error icon + descriptive text below (never red border alone).
- **Media Thumbnails & Gallery Grid:** Unboxed `10px` radius image frame, subtle `scale(1.03)` hover, `2px solid ink` outline with `3px` offset when selected. Optional privacy blur toggle.
- **Media Lists (Review / History / Trash):** Clean hairline-divided rows (`84×62px` thumb, title + mono metadata, dot + expiry, mono size, quiet `Inspect` / `Keep Forever` text action). No boxed card borders around individual rows.
- **Selection & Bulk Actions:** `Shift+Click`, checkbox, or keyboard `Space` selection reveals a quiet bottom-right monochrome floating pill bar (`N selected · Clear · Keep Forever · Review`).
- **Calendar & Date/Time Pickers:** Minimal 7-column hairline grid (`IBM Plex Mono` day numbers, subtle bottom inset rule for selected day, quiet `N items` mono label). Custom expiration picker explicitly displays resolved local date/time + IANA timezone + UTC instant.
- **Preview Lightbox:** Centered two-column sheet (`max-width: 1040px`, `16px` radius, `310px` right inspector panel) with optical blur-to-focus entrance (`blur(10px) → 0`). Shows full metadata in `IBM Plex Mono`, expiration presets, `Keep Forever`, and honest safety note.
- **Dialogs, Drawers & Context Menus:** Flat `surface` sheets with `1px ruleStrong` border and calm scrim. Confirmation dialogs default keyboard focus to `Cancel`.
- **Notifications, Progress & States:** Quiet bottom toast (`aria-live="polite"`), hairline linear progress bars, honest inline text states for **Loading**, **Empty**, **Error**, **Offline (`Pending sync`)**, and **Disabled (`fail-closed`)**.
- **Safety Confirmations:** Scoped strictly per account, device, and expiration date; displays exact count, size, recoverability, target device, and required platform approval.

---

## F. Screen Specifications & Approval Status

| Screen / Workflow | Visual Approval Status | Notes & Safety Rules |
| :--- | :--- | :--- |
| **Opening Sequence** | Owner approved | Editorial opening sequence with animated stroke drawing, masked typography reveals, and vertical curtain transition; logo artwork is a temporary placeholder. |
| **Media Library** | Visually approved (v2 Concept C) | Monumental fading index + unboxed gallery + inline search. |
| **Expiration Timeline & Calendar** | Visually approved (v2 Concept C) | Virtual date projections only; never moves files into date folders. |
| **Cleanup Review** | Visually approved (v2 Concept C) | Per-device grouping; **Windows native cleanup visibly disabled (Phase 6 fail-closed)**. |
| **Media Preview Lightbox** | Visually approved (v2 Concept C) | Optical blur-to-focus; full mono metadata; expiration ≠ deletion. |
| **Welcome & Onboarding** | Planned (inherits Concept C) | Editorial serif intro + plain-language local-first & permission explanation. |
| **Authentication & Recovery** | Planned (inherits Concept C) | Focused monochrome form; paste/autofill allowed (WCAG 3.3.8); local dev adapter notice. |
| **Home / Today** | Planned (inherits Concept C) | Calm summary + Review Queue preview + upcoming expirations. |
| **Temporary / Permanent Views** | Planned (inherits Concept C) | Filtered projections of Library using monumental index. |
| **Custom Expiration & Keep Forever** | Planned (inherits Concept C) | Shows exact local time, IANA zone, UTC instant; frozen items reject reschedule. |
| **Cleanup Confirmation Dialog** | Planned (inherits Concept C) | Exact item list, count, size, recoverability; `Cancel` default focus; verified receipts only. |
| **Trash, Restore & Operation History** | Planned (inherits Concept C) | Hairline-divided rows; immutable mono audit log. |
| **Permanent-Deletion Auth** | Planned (inherits Concept C) | Separate explicit action requiring recent authentication; never substituted for trash. |
| **Connected Devices & Sync** | Planned (inherits Concept C) | Ed25519 fingerprint, last sync, offline queue (`Pending sync` only). |
| **Notifications** | Planned (inherits Concept C) | Calm inline feed; honors OS delivery realities. |
| **Encrypted Local Vault** | Planned (Flag default: `false`) | Marked unavailable until Phase 11; separate Local vs Vault delete scopes. |
| **Settings** | Planned (inherits Concept C) | Minimal underline tabs (General, Appearance, Privacy, Security, Accessibility, Storage). |
| **Windows System Tray** | Planned (inherits Concept C) | Monochrome aperture icon (pending owner replacement), honest disabled cleanup status. |
| **Android Permissions & Capture** | Planned (inherits Concept C) | Best-effort/approximate WorkManager wording; MediaStore/SAF & system trash approval. |
| **Web Metadata Control Plane** | Planned (inherits Concept C) | Clearly metadata-only unless user opted into encrypted Vault. |

---

## G. Complete Motion Architecture

### G.1 Approved Opening Sequence (Exact v2 Extraction)
Choreographed, expressive opening experience distinct from everyday micro-interactions. **Always skippable** (`Skip` button or `Esc`), replayable, and collapses cleanly under `prefers-reduced-motion: reduce`.

| Order | Element | Start Delay | Duration | Easing | Animated Properties |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | Logo primary SVG stroke | `0ms` | `1100ms` | `editorial` (`cubic-bezier(0.22, 1, 0.36, 1)`) | `stroke-dashoffset: 180 → 0` |
| 2 | Logo secondary SVG stroke | `380ms` | `900ms` | `editorial` | `stroke-dashoffset: 90 → 0` |
| 3 | Eyebrow (`DM Serif Display`) | `520ms` | `760ms` | `editorial` | `overflow:hidden` mask, `translateY(115%) → 0%` |
| 4 | Wordmark (`Instrument Sans`) | `680ms` | `880ms` | `editorial` | `overflow:hidden` mask, `translateY(108%) → 0%` |
| 5 | Hairline divider rule | `980ms` | `720ms` | `editorial` | `width: 0 → min(340px, 72vw)` |
| 6 | Mono subtitle | `1220ms` | `500ms` | `editorial` | `opacity: 0 → 1` |
| 7 | Enter button | `1420ms` | `500ms` | `editorial` | `opacity: 0 → 1`, `translateY(10px) → 0` |
| 8 | Exit curtain (on Enter/Skip) | User trigger | `780ms` | `editorial` | `clip-path: inset(0 0 0 0) → inset(0 0 100% 0)` |

- **Total entrance choreography:** `1920ms` (with instant skip at any frame).
- **Layering:** `z-index: 900`, opaque `canvas` ground (`#F7F5F3` light / `#141414` dark).
- **Frequency rule:** Show once per cold session/onboarding or via explicit replay — never obstruct repeated daily workflow launches.

### G.2 Replaceable Animated Logo Asset Contract
Future owner-supplied logo artwork **must** plug into the opening experience without rewriting surrounding choreography, typography masks, hairline rule, or curtain exit:

- **Coordinate system:** Square SVG `viewBox="0 0 64 64"`, rendered at `68×68px` in opening overlay (scalable `16px–128px`).
- **Color tokens:** `currentColor` monochrome stroke/fill so Light (`#0D0D0D`) and Dark (`#F5F3F0`) adapt automatically.
- **Animation modes supported:**
  - *Stroke-based marks (preferred):* Expose normalized path lengths (`pathLength="100"`) or declared `data-stroke-order` attributes so the choreography component animates any number of paths identically.
  - *Filled-shape marks (alternative):* Graceful `clip-path` wipe or `opacity + scale(0.96 → 1)` over `900ms` `editorial`.
- **Separation of concerns:** Asset file holds **only** SVG geometry, accessible `role="img"` / `aria-label`, and optional static fallback. Animation timing, delays, easing, positioning, and curtain exit live strictly inside the opening-sequence host component.
- **Minimum legibility:** Must remain recognizable at `16×16` (favicon / Windows tray) and `24×24` (UI lockup).
- **Reduced motion:** Renders immediately at final settled frame with zero stroke animation.

### G.3 Everyday Application Interactions
- **Section enter:** `480ms` `editorial` (`opacity 0, translateY(14px) → 1, 0`).
- **Index thumbnail expand:** `280ms` `editorial` (`width: 0 → 56px`, `opacity: 0 → 1`).
- **Gallery hover:** `320ms` `editorial` (`scale(1) → scale(1.03)`).
- **Nav underline & calendar hover:** `150ms` `uiStandard`.
- **Lightbox optical reveal:** `420ms` `opticalExpo` (`scale(0.96), blur(10px) → scale(1), blur(0)`), backdrop `240ms` `uiStandard`.
- **Selection bar:** `240ms` `editorial` (`translateY(16px) → 0`).
- **Theme switch:** `240ms` `uiStandard` (`background-color`, `color`).
- **Performance limits:** Max `12px` animated blur, max `4` simultaneous blurred nodes, compositor-only (`transform`, `opacity`, `clip-path`). No Locomotive Scroll hijacking, no continuous marquees.

---

## H. Accessibility, Privacy & Safety

- **WCAG 2.2 AA:** `≥ 4.5:1` contrast for normal text (promote `inkSecondary` where `inkMuted` falls below `4.5:1` on `Warm Paper`), `≥ 3:1` for UI boundaries and `2px` focus rings.
- **Keyboard & Focus:** Skip link, full `Tab` / `Enter` / `Space` / `Esc` support, `Cancel` focused by default in destructive dialogs, scroll margins clear the `76px` sticky header.
- **Touch & Zoom:** `≥ 44×44px` touch targets on Android/mobile (`≥ 24×24px` web minimum); usable at `200%` zoom and Android `sp` scaling.
- **Non-color semantics:** Every lifecycle state pairs a subtle dot/icon with concise text — never color alone.
- **Safety invariants preserved:** Expiration ≠ deletion; preview before cleanup; explicit item-scoped versioned confirmation; recoverable trash distinct from permanent deletion (separate recent auth); verified receipts only; honest disabled/pending/uncertain/offline states; local-only media never uploaded by default.

---

## I. Cross-Platform Implementation Guidelines

- **Web (`apps/web` — Next.js App Router, React, TypeScript, Tailwind CSS):** Map `design-tokens.json` to CSS custom properties in Tailwind theme config. Bundle `.woff2` OFL-1.1 fonts via `next/font/local`. Virtualize large media galleries. Metadata-only unless encrypted Vault is enabled.
- **Windows (`apps/windows` — C#, .NET 10 LTS, WPF):** Map tokens to XAML `ResourceDictionary` brushes, `CornerRadius`, and `FontFamily` packed resources (`.ttf`). Honor `SystemParameters.ClientAreaAnimation`, Windows High Contrast `SystemColors`, multi-DPI scaling (`100%–250%`), and skip animated `BlurEffect` on software renderers. Tray icon uses replaceable monochrome mark and reports honest disabled cleanup status.
- **Android (`apps/android` — Kotlin, API 33+, Jetpack Compose):** Map tokens to Compose `ColorScheme`, `Typography`, and `Shapes` with bundled `.ttf` resources. Edge-to-edge `WindowInsets`, `48×48dp` touch targets, TalkBack `stateDescription`, `ValueAnimator.areAnimatorsEnabled()` reduced motion, honest best-effort WorkManager & native MediaStore/SAF approval states.

---

## J. Visual Acceptance Criteria

Before approving any future production screen, verify:
1. Fonts render **strictly** as `DM Serif Display` (headings), `Instrument Sans` (UI), `IBM Plex Mono` (`tabular-nums` metadata) — zero CDN calls, zero rejected fonts.
2. Light (`Warm Paper` `#F7F5F3`) and Dark (`Quiet Obsidian` `#141414`) match exact approved hex values and contrast targets.
3. Zero random yellow/orange/blue/green pill badges, zero nested boxed SaaS cards, zero decorative clutter.
4. Opening sequence matches the exact 8-step v2 choreography (`stroke draw → masked eyebrow → masked wordmark → expanding rule → subtitle → enter → vertical clip-path curtain`) and is skippable via `Skip` / `Esc`.
5. Animated logo is loaded through the isolated replaceable asset contract — zero hardcoded artwork dependency in layout.
6. Concept C layout fidelity: sticky 3-zone header, monumental fading index with expanding inline thumbnail, unboxed gallery grid, and rounded-top inverted `#000000` review band.
7. Safety invariants are visibly honored (Windows cleanup disabled until Phase 6 Shell gate resolves; expiration never presented as deletion).

---

## K. Explicitly Rejected Patterns

Do **not** reintroduce: unapproved font substitutions, generic SaaS sidebar dashboards, random colored status pills, excessive rounded labels, heavy nested cards, purple/neon accents, gratuitous gradients, excessive glassmorphism, scroll hijacking, continuous marquees, or generic fade-only opening animations.
