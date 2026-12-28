# Memento — Production Design System (`DESIGN.md`)

**Status:** **OWNER APPROVED — Authoritative Specification (v2.0.0)**
**Approved Date:** 2026-12-27
**Visual Direction:** Warm off-white canvas, soft warm-greige modules, charcoal structure, controlled warm-yellow accent (60 / 30 / 10)
**Typography:** `Figtree` (headings & display) · `Atkinson Hyperlegible Next` (body & metadata)
**Temporary Logo Status:** Pending future owner replacement (isolated behind §7.2; non-blocking for UI work)
**Token File Sync Status:** Synchronized with [design-tokens.json](./design-tokens.json) v2.0.0 and [motion-tokens.json](./motion-tokens.json) v2.0.0 (2026-12-27). Where any ambiguity exists, **this document is authoritative**.

> **Precedence:** This document is the single authoritative visual, typographic, copy, and motion specification for **Memento** across **Android 13+ (Kotlin / Jetpack Compose)**, **Windows 11 (WPF / .NET 10)**, and **Web (Next.js App Router / React / Tailwind CSS)**. Technical behavior, privacy, security, tenant isolation, and file-operation safety remain governed by [AGENTS.md](../../AGENTS.md) and the approved architecture documentation.

---

## 1. Visual Theme & Atmosphere

Memento is a **calm, mature, media-first temporary-media lifecycle manager** designed for everyday clarity rather than dashboard spectacle.

- **Quiet warmth, clear structure:** A warm off-white canvas carries soft warm-greige borderless content modules, anchored by charcoal structural areas and a floating charcoal navigation dock.
- **Controlled color restraint:** Warm yellow highlights only the handful of moments that deserve immediate attention — approximately **10%** of the interface. Deep terracotta-red distinguishes expired, overdue, and review-required items from ordinary schedules without making the whole screen feel alarming.
- **Human, unhurried craft:** Generous spacing, simple thin line icons, rounded modules of varied proportions, and direct product wording replace boxed SaaS card grids, decorative badges, and vague marketing copy.
- **Always readable in grayscale:** Shape, position, typography, and explicit text carry lifecycle meaning independently of color.

### 1.1 Product Naming & Brand Personality
- Always write the product name exactly as **`Memento`** — capital `M`, lowercase remaining letters. Avoid all-lowercase (`memento`) or all-caps (`MEMENTO`) brand text in UI chrome.
- Personality: Calm · Clear · Practical · Honest · Tactile · Restrained.

### 1.2 Temporary Logo & Replacement Rule
The monochrome rounded-frame aperture mark currently rendered in the opening sequence and app shell is a **temporary placeholder**. Do not treat its exact geometry as permanent branding or hardcode its path count/coordinates into surrounding layout. Future owner-supplied artwork plugs into the isolated contract in **§7.2**.

---

## 2. Color System (60 / 30 / 10 Strategy)

Maintain an approximate visual balance of:
- **60%** warm off-white and light neutral surfaces (dark graphite grounds in dark mode),
- **30%** charcoal, black, and soft warm-greige structure,
- **10%** warm-yellow accent.

### 2.1 Light Mode (Default) & Dark Mode Core Tokens

| Token | Light Mode | Dark Mode | Functional Role |
| :--- | :--- | :--- | :--- |
| `canvas` | `#F6F5EF` | `#141412` | Primary warm off-white / graphite background (~60%) |
| `module` | `#E4E3DB` | `#21211E` | Borderless soft warm-greige content modules, calendar, grouped sections |
| `moduleSoft` | `#ECEBE4` | `#1B1B18` | Quiet search wells and subtle secondary bands |
| `modulePressed` | `#D9D7CE` | `#2C2C28` | Pressed/hover feedback on greige modules |
| `controlSubtle` | `#F6F5EF` | `#2D2D29` | Soft circular icon controls resting on a module |
| `highlightSpot` | `#FBFAF6` | `#292925` | Restrained near-white spot highlight only (avoid pure `#FFFFFF` UI cards) |
| `ink` | `#191917` | `#F1F0EA` | Primary text, headings, charcoal buttons, strong structural ink |
| `inkSecondary` | `#4B4A44` | `#C4C2B9` | Supporting prose (`8.14:1` canvas / `6.90:1` module light; `9.04:1` dark) |
| `inkMetadata` | `#53514A` | `#ABA89E` | File sizes, dates, quiet captions (`7.27:1` / `6.17:1` light; `6.78:1` dark) |
| `inkQuiet` | `#5D5B53` | `#9A978D` | Empty unselected calendar dates (`5.28:1` module light; `5.52:1` dark) |
| `inkDisabled` | `#605E56` | `#959288` | Disabled text (`5.04:1` on light module) |
| `disabledFill` | `#DAD8CF` | `#2A2A26` | Non-interactive disabled control fill (e.g., disabled cleanup bar) |
| `inkInverse` | `#F6F5EF` | `#141412` | Text on solid `ink` buttons |
| `chromeDark` | `#222220` | `#0D0D0C` | Floating charcoal navigation dock, dark preview stage, opening base wave |
| `chromeDarkInk` | `#F6F5EF` | `#F1F0EA` | Primary icon/text on dark chrome |
| `chromeDarkMuted` | `#BDBBB2` | `#B8B5AC` | Inactive nav labels on dark dock (`8.28:1` on `#222220`) |
| `rule` | `rgba(25, 25, 23, 0.09)` | `rgba(241, 240, 234, 0.10)` | Thin hairline separators inside grouped sections and lists |
| `ruleStrong` | `rgba(25, 25, 23, 0.20)` | `rgba(241, 240, 234, 0.22)` | Focused dividers, sheet handles, subtle interactive rules |
| `scrim` | `rgba(25, 25, 23, 0.48)` | `rgba(0, 0, 0, 0.68)` | Bottom-sheet and modal backdrop |

### 2.2 Warm Yellow Accent (~10% Maximum)

| Token | Light Mode | Dark Mode | Usage |
| :--- | :--- | :--- | :--- |
| `accent` (Balanced — default) | `#F0CD26` | `#F2D540` | Selected calendar date circle, active nav icon pill, one key primary action |
| `accentHover` | `#E4C118` | `#E6C934` | Pressed/hover state on yellow primary controls |
| `accentDot` | `#C9A600` | `#F2D540` | Small scheduled-date dot and `Expires tonight` list dot |
| `accentOnDark` | `#F2D540` | `#F2D540` | Active label/icon highlight on charcoal dock (`10.90:1` on `#222220`) |
| `accentInk` | `#191917` | `#191917` | Text/icon placed on solid yellow fills (`11.29:1` light / `12.05:1` dark) |
| `accentSubtle` *(optional setting)* | `#E3C65A` | `#E3C65A` | Lower-intensity yellow variant (`10.47:1` with `#191917`) |
| `accentVivid` *(optional setting)* | `#F8D40F` | `#FBE03A` | Higher-intensity yellow variant (`12.09:1` with `#191917`) |

**Strict Yellow Rules:**
- **Use yellow only for:** selected calendar dates, small scheduled-date dots, active navigation, progress indicators, one important primary action on a focused screen (e.g., `Choose an expiration`, `Grant access`), and small opening-animation accents.
- **Do not** make every button, card, tab, or status yellow.
- **Do not** place yellow text on warm off-white or warm-greige backgrounds. Expiration labels such as `Expires tonight` pair **one small yellow circular dot** with **dark `ink` text** (`#191917` light / `#F1F0EA` dark).
- **Do not** style disabled cleanup buttons or danger/review actions in yellow.

### 2.3 Semantic Danger, Review & Lifecycle Colors

Keep semantic colors restrained, refined, and distinct from accent yellow. **Never use bright screaming red buttons.**

| Semantic Role | Light Mode | Dark Mode | Soft Tint (Light / Dark) | Memento Meaning |
| :--- | :--- | :--- | :--- | :--- |
| `reviewWarning` | `#A32E1C` | `#F28D7D` | `#EADDD7` / `#2E211E` | Expired, overdue, `Review required`, `Conflict needs review` |
| `reviewWarningOnAccent` | `#7A1E10` | `#7A1E10` | — | Review marker when placed inside a selected yellow circle (`6.66:1`) |
| `danger` | `#8F2D27` | `#EA9A93` | `#EBE1DE` / `#2D2120` | Failed operation, sync error, permanent-delete re-auth |
| `success` | `#1E5B3A` | `#88D4A8` | `#DCE4DC` / `#1B2720` | Verified platform receipt, active verified device dot |
| `protected` | `#2B4452` | `#AEC6D4` | — | `Kept forever`, system-protected items |
| `pending` | `#494B50` | `#C1C4CC` | — | `Offline`, `Waiting for sync`, scheduled future items |
| `unavailable` | `#5A5851` | `#9E9B92` | `#DAD8CF` / `#2A2A26` | `Cleanup disabled`, unsupported capabilities |

---

## 3. Typography Rules (100% Locally Bundled SIL OFL-1.1)

| Role | Font Family | Weights | Fallbacks | Usage |
| :--- | :--- | :--- | :--- | :--- |
| **Headings & Display** | **`Figtree`** | `500`, `600`, `700` | `"Segoe UI", "Roboto", system-ui, sans-serif` | Opening wordmark, screen titles, date headings, section titles, calendar month, major labels |
| **Body & Metadata** | **`Atkinson Hyperlegible Next`** | `400`, `500`, `600`, `700` (`tabular-nums`) | `"Atkinson Hyperlegible", "Segoe UI", "Roboto", system-ui, sans-serif` | Prose, lists, buttons, nav labels, file sizes, counts, timestamps, settings rows, disabled notices |

**Rules:**
- **Production offline rule:** Bundle `.ttf` (Android/WPF) and `.woff2` (Web) font files with their `OFL.txt` license notices locally inside each client. Zero external CDN font requests at runtime.
- **Sentence case** across headings, labels, navigation, and controls.
- **Avoid** oversized billboard headings, excessive letter spacing, decorative serif headings, and excessive monospace metadata. Use monospace *only* where character alignment is required for technical verification (e.g., Ed25519 fingerprints, operation IDs, or exact raw UTC strings).
- Use `tabular-nums` on all dates, counts, byte sizes, times, and version numbers.

### Grounded Type Scale

| Token | Family | Size | Weight | Line Height | Tracking |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `openingWordmark` | `Figtree` | `38px` (desktop clamp `38–52px`) | `700` | `1.06` | `-0.025em` |
| `screenTitle` | `Figtree` | `27px` (desktop `32px`) | `700` | `1.12` | `-0.016em` |
| `stateTitle` | `Figtree` | `25px` | `700` | `1.12` | `-0.016em` |
| `sheetTitle` | `Figtree` | `22px` | `700` | `1.15` | `-0.016em` |
| `heroCount` | `Figtree` | `36px` (`tabular-nums`) | `600` | `0.95` | `-0.02em` |
| `calendarMonth` | `Figtree` | `17.5px` | `700` | `1.20` | `-0.015em` |
| `sectionTitle` | `Figtree` | `16.5px` | `600` | `1.25` | `-0.015em` |
| `rowTitle` | `Atkinson Hyperlegible Next` | `14–14.5px` | `600` | `1.32` | `-0.005em` |
| `bodyBase` | `Atkinson Hyperlegible Next` | `14–14.5px` | `400` | `1.46` | `0` |
| `button` | `Atkinson Hyperlegible Next` | `14px` | `600` | `1.20` | `-0.005em` |
| `metadata` | `Atkinson Hyperlegible Next` | `12.5–13px` (`tabular-nums`) | `400–500` | `1.35` | `0` |
| `navLabel` | `Atkinson Hyperlegible Next` | `11.5px` | `500–600` | `1.00` | `0` |

---

## 4. Surfaces, Geometry & Component Stylings

- **Surfaces & Depth:**
  - Soft warm-greige rounded modules (`#E4E3DB` light / `#21211E` dark) sit directly on the warm off-white canvas (`#F6F5EF` / `#141412`) with **no harsh outlines and no drop shadows**.
  - Pure `#FFFFFF` card fills are avoided so surfaces blend softly and calmly.
  - Shadows are reserved for floating overlays only (the floating charcoal navigation dock and transient toast).
  - **No nested rounded cards.** Group related rows inside one flat module divided by thin `1px` `rule` hairlines, or place flat rows directly on the canvas with hairline dividers.
  - Vary module proportions to reflect hierarchy (e.g., one larger `Today` module above two smaller supporting modules on Library) rather than repeating identical SaaS card grids.
- **Corner Radii:** `8px` (`xs`), `12px` (`sm`, thumbnails), `14px` (`btn`, buttons & search well), `18px` (`md`, media frames), `22px` (`lg`, content modules & grouped sections), `26px` (`xl`, calendar module & bottom sheets), `999px` (navigation dock, circular icon buttons, selected date circle, status dots).
- **Icons:** Thin monochrome line icons (`1.65px–2.0px` stroke, rounded caps and joins). Use an icon only when it communicates real meaning or action. **Zero emoji as icons.** **Zero decorative diamonds or abstract geometric status symbols.**
- **Buttons (`≥ 48dp` touch height on Android, `≥ 44px` web/desktop):**
  - *Primary charcoal (`btnPrimary`):* `ink` fill, `inkInverse` text, `14px` rounded rectangle.
  - *Focused emphasis (`btnAccent`):* `accent` yellow fill, `#191917` text, `14px` rounded rectangle — capped to **at most one** key primary action where appropriate (e.g., `Choose an expiration`, `Grant access`).
  - *Secondary quiet (`btnQuiet`):* `module` fill, `ink` text, `14px` rounded rectangle.
  - *Disabled (`btnDisabled`):* `disabledFill`, `inkDisabled` text, non-interactive semantics — never styled yellow or red.
  - *Inline text action:* Underlined `ink` label with `44–48px` hit target.
- **Floating Bottom Navigation Dock (Android & Compact Mobile):**
  - Rounded pill charcoal bar (`#222220` light / `#0D0D0C` dark), `64dp` height, floating `16dp` from screen edges and `20dp` above bottom safe inset (`+ gesture inset`).
  - Maximum 5 destinations: **`Library`**, **`Timeline`**, **`Review`**, **`Devices`**, **`Settings`**.
  - Active item: compact yellow pill behind icon (`#F0CD26` / `#191917` icon) and yellow label (`#F2D540`).
  - Optional dot on `Review`: shown **only** when real review-required items exist (`> 0`), in accessible terracotta (`#F28D7D`), and hidden when `Review` itself is active. No decorative notification dots.
- **Forms & Text Inputs:** Flat `moduleSoft` background (`14px` radius), visible label above, clear focus ring, inline error icon + descriptive text below (never color alone).
- **Navigation Tabs / Collection Filters:** Quiet horizontal text tabs with a slim `2.5px` yellow active underline — avoid rows of outlined pill chips.
- **Media Modules & Thumbnails:** Rounded `12px` media frame inside soft greige container (`18px` radius). Keep thumbnails visually dominant; avoid overlaying large colored badges over images (only a tiny dark video-duration chip on videos). Support privacy masking (`Hide thumbnails`).
- **Confirmation Dialogs & Bottom Sheets:** Rounded-top `26px` `canvas` sheet with drag handle, `scrim` backdrop, explicit close button, and `Cancel` focused by default in destructive confirmations.

---

## 5. Status Language & Danger / Review States

### 5.1 Quiet Inline Status Treatment (No Pill Soup)
Do **not** use generic rounded status pills or badges for `Active`, `Offline`, `Off`, `Review only`, `Media access`, or `Expires tonight`. Use quiet inline text paired with a small dot or meaningful line icon:

| State | Visual Treatment | Approved Text |
| :--- | :--- | :--- |
| Expiring soon | Small yellow circular dot (`6px`) + dark `ink` text *(never yellow text on light surfaces)* | `Expires tonight` |
| Review required / overdue / expired | Deep terracotta exclamation-circle icon (`14px`) + `#A32E1C` / `#F28D7D` text | `Review required` / `Expired` |
| Sync conflict | Deep terracotta exclamation-circle icon (`14px`) + text | `Conflict needs review` |
| Active device | Small muted green dot (`6px`, `#1E5B3A` / `#88D4A8`) + `ink` text | `Active` |
| Offline | Small gray dot (`6px`, `#494B50` / `#C1C4CC`) + muted text | `Offline` |
| Pending sync | Small neutral dot (`6px`) + muted text | `Waiting for sync` |
| Media access / permission | Thin lock icon + concise text | `Permission required` · `Selected photos only` |
| Cleanup unavailable | Lock icon beside heading (when section header) + plain text | `Cleanup disabled` · `Review only` · `No files will change` |
| Protected | Plain muted text (or small lock icon) | `Kept forever` |
| Empty schedule | Plain heading & quiet subtitle | `Nothing scheduled` · `Nothing due` |

### 5.2 Danger & Review-Required Rules
- Use **deep terracotta-red** (`#A32E1C` light / `#F28D7D` dark) strictly for expired, overdue, and review-required states, and `#8F2D27` / `#EA9A93` for failures and permanent-delete re-auth.
- Always pair danger/review color with a crisp **exclamation-circle line icon** and explicit text — never rely on color alone.
- Danger markers must be noticeably stronger than the yellow scheduled dot, without turning the whole calendar or screen red.
- **Zero emoji. Zero decorative diamonds.**

---

## 6. Screen Specifications

All screens preserve Memento's core safety invariants from [AGENTS.md](../../AGENTS.md): **expiration only creates review eligibility — it never automatically deletes or trashes a file**.

| Screen | Approved Composition & Key Rules |
| :--- | :--- |
| **Opening Sequence** | Warm canvas, subtle greige organic corner shape, isolated replaceable logo stroke draw, masked short reveal (`Review before cleanup` / `Memento`), expanding hairline rule, smooth charcoal bottom transition with `Open Library` yellow button. Always skippable (`Skip` / `Esc` / Back) and replayable from Settings. |
| **Library** | `Memento` header with theme & permission round controls → date heading + compact 7-day strip (same yellow-circle date language as Timeline) → quiet review-required strip when items need review → asymmetric soft-greige modules (one large `Today` module + two smaller `Expiring soon` / `Kept forever` modules) → flat search well → text tabs with yellow underline → 2-column soft-greige media grid → calm bottom review module (`Cleanup disabled. No files will change.`). |
| **Timeline & Calendar** | Strict vertical order: **(1) Soft-greige calendar module** → **(2) 2×2 legend** (`Selected` yellow circle, `Today` thin line, `Scheduled` yellow dot, `Review required` terracotta exclamation-circle icon) → **(3) Clear date heading and count** (`Today`, `Tomorrow`, `27 December` + `2 scheduled` / `1 review required` / `Nothing scheduled`) → **(4) Compact horizontal soft-greige media list** (`56×56px` rounded left thumbnail, title, short status line · quiet size/time, right chevron, `1px` hairline divider between rows). Never stack large images above text inside Timeline rows. |
| **Media Preview** | Full-bleed dark media stage occupying the upper half (respecting privacy mask & mutually exclusive states: Loading, Available, PrivacyHidden, PermissionDenied, Missing, Unsupported, Failed) + rounded-top `canvas` sheet holding title, quiet status + size, `Choose an expiration` (yellow primary) & `Keep forever` (quiet greige), flat hairline metadata rows, and `No files will change`. |
| **Cleanup Review** | Grouped strictly by account, device, and expiration date (no cross-device batching). When disabled (e.g., read-only phase or unverified platform adapter), show **one calm soft-greige module** with small lock icon, `Cleanup disabled`, `Review only. No files will change.`, and a flat non-interactive gray button (`Move to trash · Disabled`). No bright red button, no yellow button, no pill stack. Flat hairline item rows offer `Inspect` and `Keep forever`. When real cleanup execution is later enabled, require explicit item-scoped, versioned confirmation detailing count, size, device/location, recoverability, and native platform approval. |
| **Devices & Sync** | One soft-greige sync summary module with a normal charcoal rounded-rect `Sync` button + grouped soft-greige sections with flat hairline rows: device rows (`Active` green dot / `Offline` gray dot — no pills), `Conflict needs review` (simple exclamation-circle icon), `Offline state preview`, and `Media access` (`Selected photos only` with lock icon). |
| **Settings** | Warm off-white canvas with soft-greige grouped sections, flat rows, thin hairline dividers, small line icons, and one trailing value or switch per row. No nested cards, no status pills. `Cleanup execution — Off` stays quiet and explicit. Includes theme, yellow accent intensity (if enabled), `Hide thumbnails`, `Reduce motion`, `Replay opening`, and decision timezone (IANA zone; stored instants remain UTC). |
| **Permission Required** | Calm monoline illustration, `Permission required`, concise explanation, rounded-rect yellow `Grant access`, quiet greige `Open photo picker` and `Choose a folder`, flat hairline notes (no `MANAGE_EXTERNAL_STORAGE`; access never enables automatic deletion). |
| **Offline** | Calm monoline illustration, `Offline`, `Waiting for sync. Your local library keeps working.`, charcoal `Try again`, quiet greige `Open Library`, flat hairline notes confirming queued edits remain `Waiting for sync` and never appear synced or deleted. |
| **Conflict Review** | Plain header `Review conflict` + `No file will change.` (no over-designed illustration). Two calm soft-greige comparison modules (`This phone` vs `Server`) with version numbers and a small yellow functional radio selection dot. Normal rounded-rectangle charcoal primary action (`Use server version`) + quiet greige secondary (`Keep this phone`) — no giant yellow full-width button. |
| **Trash, History & Re-Auth** *(when phase authorized)* | Flat hairline rows showing verified client receipts only; permanent deletion remains a separate explicit action requiring recent authentication and never substitutes for recoverable trash or expiration. |
| **Encrypted Vault** *(feature flag default `false`)* | Clearly unavailable until separately authorized; separate Local vs Vault delete scopes; client-side encryption disclosure. |

### 6.1 Calendar Rules (Shared Across Library Strip & Timeline)
- **Selected date:** Solid warm-yellow circle (`#F0CD26` / `#F2D540`) with high-contrast dark text (`#191917`, `11.29:1`).
- **Today:** Thin `1.5px` ink underline beneath the numeral (never an outline circle — the **only** circle on the calendar is the selected date).
- **Scheduled date:** Small yellow dot (`5–6px`) below the numeral (switches to `#191917` inside a selected yellow circle).
- **Review-required / overdue date:** Deep terracotta numeral (`#A32E1C` / `#F28D7D`) plus crisp `12px` exclamation-circle icon (`#7A1E10` inside a selected yellow circle).
- **Empty dates:** Quiet readable gray (`#5D5B53` light / `#9A978D` dark), no marker.
- Virtual date projections only — never move user files into date-named folders.

---

## 7. Motion System & Opening Sequence

Motion serves clarity, spatial continuity, and calm feedback.

### 7.1 Approved Opening Sequence
Executed once per cold onboarding or explicit Settings replay — never obstructing routine task launches. **Always skippable** (`Skip` button, `Esc` key, or Android Back) and settles instantly under reduced motion.

| Order | Element | Start Delay | Duration | Easing | Effect |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | Logo primary stroke | `0ms` | `1050ms` | `editorial` (`0.22, 1, 0.36, 1`) | Stroke draw `100 → 0` |
| 2 | Logo secondary stroke | `360ms` | `850ms` | `editorial` | Stroke draw `100 → 0` |
| 3 | Logo center dot accent | `800ms` | `420ms` | `editorial` | Subtle yellow fade + settle scale |
| 4 | Short tagline reveal | `500ms` | `680ms` | `editorial` | Masked `translateY(120%) → 0` |
| 5 | `Memento` wordmark reveal | `640ms` | `800ms` | `editorial` | Masked `translateY(115%) → 0` |
| 6 | Subtle organic shape & wave | `0–280ms` | `960–1300ms` | `editorial` | Gentle settle into rest position |
| 7 | Hairline divider rule | `920ms` | `660ms` | `editorial` | `scaleX(0 → 1)` from center |
| 8 | Subtitle & `Open Library` | `1120–1280ms` | `460–480ms` | `editorial` | Fade + short rise |
| 9 | Curtain exit (on trigger) | User trigger | `620ms` | `editorial` | `clip-path: inset(0 0 0 0) → inset(0 0 100% 0)` |

### 7.2 Replaceable Animated Logo Asset Contract
- Square SVG / vector coordinate system (`viewBox="0 0 64 64"`), rendered at `64dp` in opening overlay and scalable down to `16px`.
- Uses `currentColor` monochrome strokes with an isolated optional accent node so light and dark themes adapt automatically.
- Stroke-based marks expose normalized path lengths (`pathLength="100"`) or progress floats (`0f..1f`); filled marks fall back to a gentle opacity/clip reveal.
- Asset geometry lives isolated from choreography timings, delays, layout, and exit transitions.

### 7.3 Everyday Motion & Prohibitions
- Transitions: fast, quiet `140–240ms` `cubic-bezier(0.4, 0, 0.2, 1)` for presses, toggles, tabs, and color changes; `220–260ms` `editorial` for bottom sheets and dialog entrances (exits 20–30% faster).
- Compositor-only properties (`transform`, `opacity`, `clip-path`). No heavy animated blurs required.
- **Strictly rejected:** long preloaders, continuous marquees, exaggerated bounce springs, scroll hijacking, and animations that lock confirmation/Cancel actions or imply cleanup success before a verified client receipt.
- **Reduced motion:** Honor `@media (prefers-reduced-motion: reduce)` (Web), `ValueAnimator.areAnimatorsEnabled()` (Android), `SystemParameters.ClientAreaAnimation` (Windows), and Memento's in-app `Reduce motion` override — collapse durations and transitions to immediate settled frames.

---

## 8. Copywriting Standards

Use concise, human, practical language. Every control names its action; every error states the problem and next step.

- **Approved examples:** `Today`, `Tomorrow`, `This week`, `Expiring soon`, `Expires tonight`, `Review required`, `Conflict needs review`, `Cleanup disabled`, `Review only`, `No files will change`, `Offline`, `Waiting for sync`, `Permission required`, `Selected photos only`, `Kept forever`, `Choose an expiration`, `Nothing scheduled`, `Nothing due`, `Try again`.
- **Rejected vague/marketing copy:** Never use phrases such as *"Your media, beautifully organized."*, *"A thoughtful space for your digital memories."*, *"Seamlessly manage your content."*, *"Designed for your everyday journey."*, *"Local-first identity."*, or *"Sync runs best effort."* (When technical background caveats must be disclosed in Settings/Devices documentation, write plain facts such as *"Background checks run when Android allows, not to the exact second."*).

---

## 9. Accessibility Requirements (WCAG 2.2 AA)

- **Contrast:** Minimum **`4.5:1`** for all normal text (including empty calendar numerals, disabled text, and metadata), **`3:1`** for large text and meaningful UI icons/focus rings. Every core pairing in §2 meets or exceeds `5.04:1` (yellow fills with `#191917` text reach `10.47:1–12.09:1`; terracotta `#A32E1C` reaches `5.50:1–6.48:1`; dark terracotta `#F28D7D` reaches `6.83:1–7.80:1`).
- **Non-color semantics:** Selected, today, scheduled, review-required, active, offline, pending, and error states combine shape/icon and explicit text — never color alone.
- **Focus & Keyboard:** Visible `2px` high-contrast focus indicator (`#191917` on light, `#F2D540` on dark chrome), logical tab order, `Esc` dismisses sheets and skips opening, `Cancel` receives default focus in destructive dialogs, scroll insets clear the floating navigation dock.
- **TalkBack & Assistive Tech:** Descriptive `contentDescription` / `aria-label` on icon buttons, calendar cells (e.g., `"25 December, 1 scheduled, review required"`), switches, and navigation tabs (`selected` / `current`); announce `Cleanup disabled` and `disabled` state honestly; live regions announce sync/schedule updates without stealing focus.
- **Touch Targets:** Minimum **`48×48dp`** on Android (`≥ 44×44px` on touch/mobile web, `≥ 24×24px` pointer minimum on desktop web).
- **Large Text & Zoom:** Support Android `sp` scaling and web `200%` zoom without clipping labels, hiding actions behind the dock, or breaking calendar/row layout.
- **Reduced Motion:** Full compliance across OS preferences and the in-app `Reduce motion` setting (§7.3).
- **Safe Authentication:** Allow paste and password managers (WCAG 3.3.8) in sign-in and re-authentication flows.

---

## 10. Cross-Platform Adaptation

- **Android (`apps/android` — Kotlin, API 33+, Jetpack Compose):** Map §2 tokens to Compose theme colors, `Figtree` and `Atkinson Hyperlegible Next` bundled `.ttf` resources, edge-to-edge `WindowInsets`, `48dp` touch targets, floating charcoal `NavigationBar`/dock, and honest MediaStore/SAF permission & WorkManager timing states. Adaptive layouts use NavigationRail (`600–839dp`) and two-pane views (`≥ 840dp`).
- **Windows (`apps/windows` — C#, .NET 10 LTS, WPF):** Map tokens to XAML `ResourceDictionary` brushes with bundled `.ttf` fonts; respect Windows High Contrast `SystemColors`, multi-DPI scaling (`100%–250%`), keyboard-first shortcuts (`Ctrl+K`, `Space`, `Esc`), and honest Recycle Bin / disabled-cleanup status in the window and system tray.
- **Web (`apps/web` — Next.js App Router, React, TypeScript, Tailwind CSS):** Map tokens to CSS custom properties with locally bundled `.woff2` fonts (`next/font/local`). Clearly present metadata-only scope (no local filesystem scanning or direct local file deletion). Maintain responsive layouts across mobile, tablet, and desktop.

---

## 11. Explicitly Rejected Patterns

Do **not** introduce:
- Bright red buttons or aggressive neon warning banners.
- Generic rounded status pill badges for `Active`, `Offline`, `Off`, `Review only`, or `Media access`.
- Decorative diamond markers, floating decorative yellow dots, or emoji used as icons.
- Over-designed abstract illustrations on Conflict Review or empty states.
- Pure `#FFFFFF` card grids with harsh gray outlines or nested cards inside cards.
- Oversized serif headings, excessive letter spacing, or decorative monospace across ordinary UI.
- Yellow text on warm off-white or warm-greige backgrounds.
- All-lowercase (`memento`) or all-uppercase (`MEMENTO`) brand wordmarks.
- Vague marketing copy or simulated/optimistic cleanup success states.
- Long preloaders, continuous marquees, exaggerated bounce, or scroll hijacking.
