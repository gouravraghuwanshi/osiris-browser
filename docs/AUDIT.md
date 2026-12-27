# OSIRIS detect-only audit

Branch: `chore/audit-tooling-detect-only` — **tooling only, no app fixes.**

This adds detectors for the class of bugs that compile fine and fail silently
at runtime (a script/asset/bridge/engine that never loads, with no log).
It intentionally does **not** fix anything it finds. Fixing is a follow-up
decision once the findings below are reviewed.

## How to run

```sh
sh tools/audit.sh        # bridge contracts, assets, JS syntax, silent swallows
./gradlew testDebugUnitTest lintDebug assembleDebug
cargo test --release --manifest-path rust/adblock-jni/Cargo.toml
```

`tools/audit.py` (stdlib-only Python, wrapped by `tools/audit.sh`) checks:

| Check | Level | What it catches |
|---|---|---|
| JS→Kotlin bridge contract per activity (`addJavascriptInterface` registrations vs calls in `assets/*.js`, `home.html`, and the injected JS in `Downloads.kt`) | FAIL | A JS call to a method the registered bridge class does not expose — e.g. a `BrowserActivity`-only method missing from `WebAppActivity`'s bridge. This is the `docs/BUGS.md` H6 class. |
| Asset existence (`asset("…")` / `assets.open("…")` in `PageScripts.kt`, `Adblock.kt`) | FAIL | Code referencing an asset file that is not in `app/src/main/assets/`. |
| JS syntax (`node --check` on every `assets/*.js`) | FAIL | Syntax errors in injected page scripts, which otherwise surface only as a silently dead feature. |
| Dead `@JavascriptInterface` methods (registered, never called from JS) | WARN | Bridge surface added for a call site that doesn't exist / was removed. |
| Silent-swallow candidates (`getOrNull() ?: return …` in critical files) | WARN | Load/parse failures that vanish with no log or status — the adblock-resources class (`Adblock.kt:213`, `adblock/Adblock.kt` deserialize → `0L`). |
| Empty JS catches (`catch(_){}`) | WARN | Injected-JS failures hidden from any observer. |
| Inventory: unit/instrumented/Rust test counts, CI, lint/detekt config presence | INFO | Missing safety nets. |

Exit code is `1` iff any FAIL. WARNs are a triage list, not a gate (yet).

Supporting files:

- `.github/workflows/audit.yml` — CI jobs: `audit` (this script + `node --check`),
  `unit` (`testDebugUnitTest lintDebug assembleDebug`), `rust` (`cargo test --release`).
  The `audit` job is **expected to be red until the FAIL below is fixed** — that is
  the gate working, not a broken workflow.
- `.semgrep/osiris.yml` — the same patterns as inline PR warnings
  (`osiris-silent-get-or-null-return`, `osiris-empty-js-catch`). Non-blocking
  in this phase; `tools/audit.py` is the blocking gate.

Out of scope for this phase (needs a separate decision): Android Lint/detekt
config with a baseline, instrumented `androidTest` WebView smoke tests, a
runtime health page, and making the WARN sites log properly. An LSP
(Kotlin LS / rust-analyzer) would not catch any of the FAILs above — they are
all runtime/contract failures, not compile errors.

## First run findings (2026-12-26, this branch)

`sh tools/audit.sh` → **1 FAIL, 40 WARN, 11 INFO**, exit 1.

### FAIL

- **FOCUS bridge contract (PWAs):** `assets/focus.js:39` calls
  `__emberFocus.tapEdit()`, but `AppFocusBridge` in `WebAppActivity.kt`
  exposes only `focus()`. `BrowserActivity`'s `FocusBridge` does expose
  `tapEdit()`. Effect: in standalone Web Apps the tap-focus→IME rescue in
  `focus.js` silently no-ops (the call is wrapped in `try{…}catch(_){}`).
  Already tracked manually as `docs/BUGS.md` **H6** — the audit rediscovers
  it mechanically, which is the point. **Not fixed in this branch.**

### WARN highlights (full output: run the script)

- `FOCUS`: `AppFocusBridge.focus()` is registered but never called from JS (dead surface).
- Silent-swallow candidates in critical paths, notably
  `adblock/Adblock.kt:213` (`adblock-resources.json` load → `?: return`, no log/status)
  and `adblock/Adblock.kt:291`, plus sites in `BrowserActivity.kt` (1119, 2014, 2323, 3841),
  `WebAppActivity.kt` (648, 685), `ext/Extensions.kt` (697, 1044).
- App-wide: **222** swallow-style Kotlin sites (`getOrNull`/`getOrDefault`/`catch`)
  vs **5** `Log.*` calls.
- **28** empty JS catches across `cosmetic.js`, `media.js`, `scroll.js`, `focus.js`, `reader.js`
  (several wrap bridge calls, e.g. `cosmetic.js:71` `ab.cspBlocked`, `scroll.js:7` `__emberScroll.top`).

### INFO / inventory

- Referenced assets all present: `adblock-resources.json`, `cosmetic.js`, `focus.js`, `media.js`, `paper.js`, `scroll.js`.
- `node --check`: 6 JS files OK.
- Kotlin unit tests: **88** `@Test`. Rust tests: **6** `#[test]` (all pass locally,
  2 `unused_mut` warnings in `rust/adblock-jni/src/lib.rs`).
- Instrumented tests (`app/src/androidTest`): **ABSENT**.
- detekt / ktlint / `lint.xml` configs: **ABSENT** (Android Lint itself runs via Gradle).
- CI: none existed before this branch.

### Android Lint (`./gradlew lintDebug`, run locally 2026-12-26)

**FAILED: 4 errors, 103 warnings.** `testDebugUnitTest` itself passed
(cached/up-to-date locally; CI runs it fresh). All 4 errors are `NewApi`
(minSdk 26):

| Location | Requires | Guarded? |
|---|---|---|
| `ui/FunkyText.kt:164` `TypefaceSpan(Typeface)` | API 28 | Yes at call sites (`SDK_INT < 28` → `write()`, lines 36/53) — lint wants `@RequiresApi(28)` on `wave()` |
| `WebViewSetup.kt:84` `SslCertificate.x509Certificate` | API 29 | Inside `runCatching` → silently falls back to `"no-cert"` on API 26–28 |
| `res/values/themes.xml:9`, `res/values-night/themes.xml:9` `windowLightNavigationBar` | API 27 | No `values-v27` split — attribute is simply ignored pre-27 |

So no crash is implied by these four, but they **block `lintDebug`** (default
`abortOnError`), which means the CI `unit` job as written fails until they are
annotated/baselined/fixed. That decision is deliberately not made in this
detect-only branch.

Top warning categories: `RequiresFeature` (36, mostly WebViewCompat/MULTI_PROFILE
guards), `ClickableViewAccessibility` (18), `ObsoleteSdkInt` (8),
`UnusedResources` (7), `ViewConstructor` (5), `StaticFieldLeak` (4),
`WebViewClientOnReceivedSslError` (2), `DefaultLocale` (2).

## Status update (2026-12-27, `fix/audit-gate-green`)

Phases 1 & 2 of `docs/CODE-HEALTH-PLAN.md` resolved the blocking gates on `fix/audit-gate-green`:

- `sh tools/audit.sh` → **OK (0 fail, 39 warn, 11 info)** — `AppFocusBridge.tapEdit()` added (`822d7d9`), clearing both the `FOCUS` FAIL and the dead `focus()` WARN.
- `./gradlew testDebugUnitTest lintDebug assembleDebug` → **BUILD SUCCESSFUL** — all 4 `NewApi` lint errors fixed (`cdf09f9`).
- `.github/workflows/audit.yml` now includes `cargo clippy -- -D warnings` and a non-blocking `semgrep` job (`850af59`).
- `Diag.kt` + `WebChromeClient.onConsoleMessage()` capture JS errors (`d29ef9a`); silent swallows in `Adblock.kt`, `Downloads.kt`, and `Extensions.kt` report to `Diag` (`8681b2a`); **Settings → Diagnostics** surfaces live health & recent events (`c5a6ad7`).
- App-wide ratio is now **223** swallow-style sites vs **9** `Log.*` calls (critical paths routed through `Diag.report`).
- **Phase 3:** Detekt `1.23.8` configured in `config/detekt/detekt.yml` with `config/detekt/baseline.xml` (7 existing findings baselined; `./gradlew detekt` passes with **0 new smells** and is wired into `.github/workflows/audit.yml`). `.semgrep/osiris.yml` expanded with `osiris-eval-js-null-callback`, `osiris-ui-raw-color-parse`, and `osiris-ui-direct-elevation`.
- **Phase 4:** Added `tools/smoke-webview.mjs` (zero-dep Node 22 CDP smoke test verifying `adblock-resources.json`, bridge non-leakage, zero crashes, and zero `[OSIRIS-JS]` errors) and `tools/verify.sh` (single runner covering `audit.sh`, `testDebugUnitTest`, `detekt`, `lintDebug`, `assembleDebug`, Rust tests, and optional `--device`). Verification rule added to `AGENTS.md`.
