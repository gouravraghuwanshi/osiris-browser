# OSIRIS Code-Health & Silent-Failure Prevention Plan

> Status: **Phases 1, 2 & 3 complete on `fix/audit-gate-green`; Phase 4 pending.**
> Branch: `fix/audit-gate-green` (branched from `chore/audit-tooling-detect-only` @ `2eb134b`, based on `main` @ `81b6319`).

## Core Diagnosis
- **No single LSP, plugin, or skill solves this.** LSPs catch single-language compile/type errors. OSIRIS breaks at:
  1. **Cross-language seams** (Kotlin ↔ injected `assets/*.js` ↔ Rust JNI)
  2. **Silent swallows** (`runCatching { ... }.getOrNull() ?: return`, empty JS `catch (_) {}`) — currently **222** swallow-style Kotlin sites vs **5** `Log.*` calls
  3. **Runtime WebView / OS behavior** (CSP blocking scriptlets, `blob:` URL revocation, FGS/PiP restrictions)
  4. **UI drift** (hardcoded colors, shadows, radii, `dp` bypassing `Kit.kt` / `Palette`)

## Already Present on `chore/audit-tooling-detect-only` (`3dfb880`)
- `tools/audit.py` + `tools/audit.sh` — bridge contracts, asset existence, `node --check`, silent-swallow scan, inventory (1 FAIL: `focus.js` `tapEdit()` missing from `WebAppActivity` `AppFocusBridge`; 40 WARN; 11 INFO)
- `.github/workflows/audit.yml` — `audit`, `unit` (`testDebugUnitTest lintDebug assembleDebug`), `rust` (`cargo test --release`)
- `.semgrep/osiris.yml` — starter `WARNING` rules (`osiris-silent-get-or-null-return`, `osiris-empty-js-catch`)
- `docs/AUDIT.md` — baseline findings (**88** `@Test` Kotlin tests, **6** Rust tests, **0** `androidTest`, `lintDebug` **4 `NewApi` errors + 103 warnings**)

## Deferred / Skipped (Low ROI for Now)
- **SonarQube** — overkill for a single repo.
- **ktlint** — formatting only; doesn't catch broken behavior.
- **Sentry / GlitchTip** — adds SDK/privacy/APK-size decisions; defer to P2 (opt-in only).
- **Maestro / Mobile MCP** — nice later; heavier than a small CDP/WebView smoke script for adblock & JS errors.

---

## Phased Execution Route (one focused commit per step)

### Phase 1 — Make the existing gate green & strict *(Done on `fix/audit-gate-green`)*
1. ~~Fix the 1 `tools/audit.py` FAIL: add `tapEdit()` to `WebAppActivity`'s `AppFocusBridge` (`BUGS.md` H6).~~ (`822d7d9`)
2. ~~Fix the 4 `lintDebug` `NewApi` errors (`FunkyText.kt:164`, `WebViewSetup.kt:84`, `values/themes.xml:9`, `values-night/themes.xml:9`) so CI `lintDebug` passes.~~ (`cdf09f9`)
3. ~~Expand `.github/workflows/audit.yml` with `cargo clippy -- -D warnings` (in `rust/adblock-jni/`) and Semgrep (non-blocking warnings initially).~~ (`850af59`)

### Phase 2 — Stop silent failures (debug + adblock + diagnostics) *(Done on `fix/audit-gate-green`)*
4. ~~Wire `WebChromeClient.onConsoleMessage()` in `BrowserActivity` and `WebAppActivity` (debug builds → `[OSIRIS-JS]` Logcat tag; track counts in `Diag.kt`).~~ (`d29ef9a`)
5. ~~Add a lightweight `Diag.kt` helper (zero external SDK / APK bloat) and replace silent swallows in critical paths:~~ (`8681b2a`)
   - `adblock/Adblock.kt` (`adblock-resources.json` load + `useResources` JNI + deserialize → `0L` + popup rules + `cspBlocked`)
   - `Downloads.kt` (`Bridge.fail()` error message logging)
   - `ext/Extensions.kt` (malformed WebMessage JSON & Stylus compile failure)
6. ~~Add a minimal **Diagnostics / Health** readout (**Settings → Diagnostics**: engine handle, status, resource count, popup rules, CSP-blocked count, app/JS error counts, recent events).~~ (`c5a6ad7`)

### Phase 3 — Lock in Kotlin & UI standards (with baseline) *(Done on `fix/audit-gate-green`)*
7. ~~Add **Detekt** to Gradle with `config/detekt/detekt.yml` and `config/detekt/baseline.xml` (`SwallowedException`, `TooGenericExceptionCaught`, `NotImplementedDeclaration`, `EmptyCatchBlock`, `PrintStackTrace`, `UnreachableCode`) so new violations fail CI without blocking on legacy code (7 baselined issues, 0 new smells).~~
8. ~~Expand `.semgrep/osiris.yml` with:~~
   - `evaluateJavascript(..., null)` in critical files (`adblock/`, `ext/`, `Downloads.kt`, `PageScripts.kt`)
   - **UI consistency** rules (`Color.parseColor` and direct `elevation =` outside `Kit.kt` / `Palette.kt` / `Island.kt`)

### Phase 4 — Real WebView verification & agent enforcement
9. Add a small local-fixture **WebView smoke test** (CDP/Node script over `adb` on debug builds, and/or `androidTest` Espresso-Web) verifying:
   - Known tracker URL is blocked (and normal resource / main frame is not)
   - `adblock-resources.json` count > 0
   - Scriptlet executes & cosmetic rule hides test DOM node
   - Zero `[OSIRIS-JS]` console errors
10. Add a single `tools/verify.sh` runner and wire it into `.agents/skills/` (or a pre-commit hook) so future edits must pass checks before completion.

## Git Discipline
- Keep `main` untouched until explicitly approved.
- Branch cleanly from `chore/audit-tooling-detect-only` for Phase 1.
- One focused conventional commit per step; stage explicit paths only.
- Update `docs/FEATURES.md` / `docs/BUGS.md` in the same commit when behavior or tracked bugs change.
- No pushes, tags, or releases without explicit user approval.
