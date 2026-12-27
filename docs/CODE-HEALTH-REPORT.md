# OSIRIS Code-Health Report: Catching Silent Breakage Before Users Report It

**Subject:** Why defects in this browser are discovered by users instead of by tooling, which tool categories help against which defect classes, and what the current codebase shows when inspected for those classes.
**Date:** 27 December 2026
**Status note (2026-12-27, `fix/audit-gate-green`):** The inspection below captures the baseline before fixes. Phases 1 & 2 of [CODE-HEALTH-PLAN.md](CODE-HEALTH-PLAN.md) have since been implemented on `fix/audit-gate-green` (`822d7d9`..`c5a6ad7`): `AppFocusBridge.tapEdit()` fixed, all 4 `lintDebug` `NewApi` errors fixed, CI gate (`audit.yml`) updated with `cargo clippy` + Semgrep, `Diag.kt` + `onConsoleMessage()` added, critical silent swallows in `Adblock.kt` / `Downloads.kt` / `Extensions.kt` routed to `Diag.report`, and **Settings → Diagnostics** added. Phases 3 & 4 (Detekt baseline, expanded UI/JS Semgrep rules, WebView smoke tests) remain pending.

---

## 1. Executive summary

The dominant risk in this codebase is not code that fails to compile. It is code that compiles, runs, and quietly does nothing — a filter engine that never loads, a scriptlet that never registers, a JavaScript bridge method that does not exist on one of the two activities, an injected script whose error is swallowed by an empty `catch`. The user-visible symptom arrives late and from outside: *"I see more ads than Brave."*

No single tool category detects this class of failure:

- **LSPs** (language servers) catch compile-time errors. These defects are runtime/contract failures, so an LSP would not have caught any of them.
- **Agent skills** are instructions to an AI assistant. They improve the odds an assistant checks the right things; they enforce nothing on their own.
- **Static analysis** (Android Lint, detekt, Clippy, Semgrep) catches suspicious patterns, including — with custom rules — the silent-swallow pattern itself.
- **Tests** catch behaviour, but only the behaviour that is tested. Pure-logic unit tests cannot exercise WebView injection, JS bridges, or native asset loading.
- **CI** makes all of the above run on every change instead of only when someone remembers.
- **A runtime health check** is the only layer that directly answers "is the adblock engine, its scriptlets, and every JS bridge actually alive right now on this device?"

The current state: 88 Kotlin unit tests and 6 Rust tests exist and pass, but there are no instrumented (on-device/WebView) tests, no static-analysis configuration, and — at the time of inspection — no CI. Android Lint, run for the first time against this tree, reports 4 errors and 103 warnings. A bridge-contract inspection finds one definite break (Section 4.1).

**Recommendation in one line:** layer them — CI gate first, loud failures on critical load paths second, a JS↔Kotlin bridge contract check third, instrumented smoke tests fourth, runtime health page last. Details and priorities in Sections 5–6.

---

## 2. The failure pattern

### 2.1 Silent swallowing is the house style

Across `app/src/main/java`:

- **222** swallow-style sites (`runCatching { … }.getOrNull()`, `.getOrDefault(…)`, bare `catch`)
- **5** `Log.*` calls

A failure at most of these sites produces no log line, no status text, and no user-visible signal. Concrete examples on critical paths:

| Site | What happens on failure |
|---|---|
| `adblock/Adblock.kt:213` — loading `assets/adblock-resources.json` via `runCatching{…}.getOrNull() ?: return` | uBO scriptlets and redirect stubs silently never register; network blocking still works, so the browser *looks* protected while scriptlet-based anti-adblock measures are dead. This is the "more ads than Brave" class. |
| `adblock/Adblock.kt:74` — deserializing the cached engine, `getOrDefault(0L)` | `handle == 0L` means no engine and no blocking; recovery depends on a later `updateNow()`, with nothing surfaced to the user meanwhile. |
| `adblock/Adblock.kt:291` | Caller host-parse failure returns `false` with no trace. |

The engine *does* have a status channel (`Adblock.setStatus()`), and scriptlet loading *does* log a count (`Adblock.kt:215`, `resources: $n`) — but a count of `0` is indistinguishable from success to anyone not watching logcat, and no UI surface treats it as an error.

### 2.2 Duplicated activity code drifts apart

`BrowserActivity` and `WebAppActivity` each register their own bridge classes for the same JS slots (AB, MEDIA, SCROLL, FOCUS, DL). Every such pair is a parity obligation. Drift is invisible at compile time because the JS call sites are strings against random per-launch bridge names (`PageScripts.kt`), and it is invisible at runtime because the calls are wrapped in empty catches (Section 4.1).

### 2.3 Injected JS carries no safety net

The page scripts (`assets/cosmetic.js`, `media.js`, `scroll.js`, `focus.js`, `reader.js`, `paper.js` — 963 lines) run inside every page. A syntax error, a missing bridge method, or an exception in any of them degrades a feature with no signal anywhere. There are **28 empty `catch` blocks** in these files, several of them wrapping bridge calls directly (e.g. `cosmetic.js:71` `ab.cspBlocked(...)`, `scroll.js:7` `__emberScroll.top(...)`, `focus.js:39` `__emberFocus.tapEdit()`).

---

## 3. Research: tool categories vs. defect classes

Terminology first, because the four are often conflated:

- **LSP** — Language Server Protocol: the editor↔language-server standard behind go-to-definition, rename, and inline diagnostics (Kotlin Language Server, rust-analyzer). A *development-experience* tool.
- **Skill** — an Agent Skills-format instruction file (`SKILL.md`) that tells an AI coding assistant how to work in this repo. Guidance, not enforcement.
- **Plugin** — ambiguous: a Gradle plugin (detekt, ktlint), an IDE inspection pack, or an editor plugin. In build terms these are *static-analysis* integrations.
- **ASP** — no standard meaning in this context (ASP.NET is unrelated; "application security testing" is usually AST/SAST). The useful categories are below.

| Category | Examples | Catches silent runtime breakage? | Fit for this codebase |
|---|---|---|---|
| LSP / IDE diagnostics | Kotlin LS, rust-analyzer, Android Studio inspections | **No.** Compile/type/navigation only. Every defect in Section 4 compiles cleanly. | Worth having in the editor for refactors; zero value as a detection strategy here. |
| Agent skills | Repo-local `SKILL.md` instructions for coding assistants | **Indirectly.** An assistant prompted to run checks is more likely to run them; nothing runs automatically or blocks a release. | Useful only as a thin layer on top of deterministic scripts (see §5.4). |
| Static analysis — platform | Android Lint | **Partially.** Android-API misuse, `NewApi`, manifest/resource issues (Section 4.4). Cannot judge whether `resources: 0` means broken. | High value, already available via Gradle; needs a baseline so legacy findings don't flood. |
| Static analysis — Kotlin/Rust quality | detekt, Clippy | **Partially.** Swallowed exceptions, complexity, suspicious constructs. | Good second layer; detekt rules like swallowed-exception exist but need configuration. |
| Static analysis — custom rules | Semgrep | **Yes, for patterns.** A ~20-line rule can ban the exact `getOrNull() ?: return` shape in critical packages without a log/status. | Highest value-per-hour for the §2.1 pattern. |
| Formatting | ktlint | **No.** Style only. | Skip; low return for this problem. |
| Unit tests (JVM) | Existing 88 `@Test` | **Partially.** Pure logic (URL parsing, popup rules, prefs) — already in good shape. Cannot touch WebView, JNI asset loads, or injected JS. | Keep; expand only where logic is pure. |
| Component tests (JVM + Android framework) | Robolectric | **Partially.** Android-framework behaviour on the JVM without a device. | Useful middle layer for `Prefs`/`Db`/download plumbing. |
| Instrumented tests (real WebView) | `androidTest`, UI Automator | **Yes.** The only way to prove document-start scripts run, cosmetic rules hide elements, known trackers are blocked, and bridges respond. | The missing layer (§4.5). A local bundled test page makes it deterministic and network-free. |
| JS unit tests | Node + jsdom harnesses for `assets/*.js` | **Yes, for the JS half.** Syntax checks and stub-bridge tests catch errors that currently present as dead features. | Cheap: the assets are plain scripts, checkable in CI with `node --check`. |
| Bridge contract checks | Script comparing `@JavascriptInterface` methods per registered bridge vs. JS call sites | **Yes, precisely.** This is the only automated check that sees across the Kotlin↔JS string boundary (§4.1). | Small, deterministic, high yield. Guarded (existence-checked) calls should be classified optional, unguarded calls as failures. |
| CI | GitHub Actions running the above on every push/PR | **Enables all of the above.** Without it, every check is voluntary. | The force multiplier; one workflow file. |
| Runtime self-check | Hidden health page verifying engine handle ≠ 0, resources > 0, probe cosmetic/scriptlet rules, bridge method presence | **Yes, directly.** Answers "is adblocking actually alive on this install?" — the original incident question. | The layer no linter or test farm substitutes for. |
| Crash reporting | Sentry/ACRA-class reporting | **Partially.** Catches crashes, not silent non-function; sits uneasily with a privacy browser unless strictly opt-in. A local "export diagnostics" log fits the product better. | Optional, opt-in only. |

**Conclusion of the research:** the question "is there a plugin/skill/LSP that tells me the code is not working?" has no single-tool answer, because the defects live on boundaries none of those tools observe: Kotlin↔JS strings, asset loading at runtime, JNI handles, and WebView lifecycle. Detection requires one deterministic check per boundary, run automatically.

---

## 4. Findings from inspecting the current tree

### 4.1 Bridge contract break — FOCUS slot in standalone Web Apps (definite)

`assets/focus.js:39` calls `__emberFocus.tapEdit()`. `BrowserActivity`'s `FocusBridge` exposes `tapEdit()`; `WebAppActivity`'s `AppFocusBridge` exposes only `focus()`, which no JS calls. Effect: in standalone Web Apps (PWAs), the tap-to-focus→IME rescue in `focus.js` silently does nothing, hidden by `try{…}catch(_){}` on the same line. All other slots are in parity:

| Slot | BrowserActivity bridge | WebAppActivity bridge | JS calls | Parity |
|---|---|---|---|---|
| AB | `Adblock.Bridge` | same class | `cosmetic`, `cspBlocked`, `generic` | ✓ |
| MEDIA | `MediaBridge` | `AppMediaBridge` | `bg`, `video`, `state`, `progress`, `art` | ✓ |
| SCROLL | `ScrollBridge` | `AppScrollBridge` | `top`, `scroll`, `barColor` | ✓ (WebApp `scroll`/`barColor` are no-op stubs) |
| FOCUS | `FocusBridge: {tapEdit}` | `AppFocusBridge: {focus}` | `tapEdit` | **✗** |
| DL | `Downloads.Bridge` | same class | `begin`, `chunk`, `end`, `fail` | ✓ |
| HOME | `HomeBridge` (home tab only, by design) | — | `data`, `search`, `tick`, `editHome`, `favMenu`, `noting`, `setClock`, `setNote`, `later`, `tab` | ✓ |

This defect class is already tracked manually as item H6 in `docs/BUGS.md`. A contract check (§3) finds it mechanically on every run.

### 4.2 Silent-swallow candidates on critical paths (warnings)

`getOrNull() ?: return …` shapes in critical files include `adblock/Adblock.kt:213, 291`, `BrowserActivity.kt:1119, 2014, 2323, 3841`, `WebAppActivity.kt:648, 685`, and `ext/Extensions.kt:697, 1044`. Not all are bugs — several are legitimate early-outs (e.g. `Uri.parse` guards) — but none of them log anything, so a real failure and a benign one are indistinguishable after the fact. App-wide ratio: 222 swallow-style sites vs. 5 log calls.

### 4.3 Empty JS catches (28)

Spread across `cosmetic.js` (8), `media.js` (13), `focus.js` (3), `scroll.js` (3), `reader.js` (1). Some guard genuinely optional page APIs; the ones wrapping bridge calls (`cosmetic.js:71/252`, `scroll.js:7/23`, `focus.js:39`) convert bridge-contract breaks into silent feature loss.

### 4.4 Android Lint — 4 errors, 103 warnings (first run against this tree)

`testDebugUnitTest` passes; `lintDebug` aborts on 4 `NewApi` errors (minSdk 26). Assessed individually, none implies a crash:

| Location | Needs | Assessment |
|---|---|---|
| `ui/FunkyText.kt:164` `TypefaceSpan(Typeface)` | API 28 | Guarded at call sites (`SDK_INT < 28` falls back to `write()`, lines 36/53). Needs `@RequiresApi(28)` on `wave()` to satisfy lint. |
| `WebViewSetup.kt:84` `SslCertificate.x509Certificate` | API 29 | Inside `runCatching`: on API 26–28 the SSL-bypass key silently degrades to `"no-cert"` (no cert hash in the pinning key). Behavioural note, not a crash. |
| `res/values/themes.xml:9`, `res/values-night/themes.xml:9` `windowLightNavigationBar` | API 27 | No `values-v27` split; attribute ignored pre-27. Cosmetic only. |

Because Lint aborts on errors by default, these four block any `lintDebug`-gated pipeline until they are annotated, baselined, or fixed — a policy decision, not an automatic one.

Top warning categories: `RequiresFeature` ×36 (WebViewCompat / `MULTI_PROFILE` feature guards — many plausibly intentional, some wrapped in `runCatching`), `ClickableViewAccessibility` ×18, `ObsoleteSdkInt` ×8, `UnusedResources` ×7, `ViewConstructor` ×5, `StaticFieldLeak` ×4, `WebViewClientOnReceivedSslError` ×2, `DefaultLocale` ×2.

### 4.5 Test and tooling inventory

| Safety net | State |
|---|---|
| Kotlin JVM unit tests | 88 `@Test`, passing |
| Rust tests (`cargo test`) | 6 tests, passing (2 `unused_mut` warnings, `rust/adblock-jni/src/lib.rs:151,177`) |
| Instrumented tests (`app/src/androidTest`) | **Absent** — no on-device/WebView verification exists |
| JS syntax/behaviour tests | **Absent** — 963 lines of injected JS with no automated check |
| detekt / ktlint configuration | **Absent** |
| Android Lint baseline (`lint-baseline.xml`) | **Absent** — hence §4.4 blocks rather than informs |
| CI | **Absent** at inspection time — every check above is manual |
| Structured runtime logging / health surface | **Effectively absent** — 5 log calls app-wide; engine status exists but failure states (`handle == 0`, `resources == 0`) are not surfaced as errors |

Manual tracking (`docs/BUGS.md`, with deferred H/M audit items) is currently the *only* systematic detection mechanism — which is precisely why discovery depends on a user noticing ads.

---

## 5. Recommended programme, in priority order

### 5.1 CI gate (do first — enables everything else)

One workflow running, on every push/PR: Kotlin unit tests, `lintDebug`, `assembleDebug`, `cargo test --release`, `node --check` on `assets/*.js`, and the bridge-contract check (§5.3). Expected initial state: red on the §4.1 contract break and the §4.4 lint errors. That red build is the gate working.

### 5.2 Make critical load paths fail loudly

- `Adblock.addResources()`: `resources == 0` → error status (visible in the Shield panel), not a log line.
- Engine deserialize/build: `handle == 0L` → persistent, visible "adblock unavailable" state with the existing retry path.
- `PageScripts` asset loading and `PopupBlocker.compile` failures → logged and surfaced.
- A Semgrep rule banning bare `getOrNull() ?: return` in `adblock/`, `ext/`, and `Downloads.kt` without a log/status call, so the pattern cannot regrow. Benign sites elsewhere stay warnings.

### 5.3 Bridge-contract check

A small deterministic script: extract every `@JavascriptInterface` method per registered bridge class (per activity), extract every JS call site (asset files, `home.html`, and the injected script string in `Downloads.kt`), fail on unguarded misses, warn on dead methods and on guarded-but-absent optional calls. This single check covers the entire §4.1 class permanently.

### 5.4 Instrumented smoke tests + JS tests

- `androidTest` against a bundled local test page (no network): a known tracker request must be blocked, a cosmetic-rule element must be hidden, a scriptlet rule must neutralise its target, a `blob:` download must complete. Nightly in CI or via the existing on-phone workflow.
- Node-based tests for `assets/*.js` with stub bridges: `cosmetic.js` selector/scriptlet paths, `media.js` state reporting, `focus.js` tap handling.
- Only after these scripts exist, an `osiris-audit` agent skill is worth adding — as instructions to *run* them and triage `docs/BUGS.md`. Skill first, scripts later would be theatre.

### 5.5 Runtime health surface

A hidden health page (e.g. `osiris://health`, debug builds or a Settings entry) that actively verifies: engine handle non-zero, resources count > 0, lists freshness, a probe cosmetic rule and scriptlet rule against a data URL, presence of every expected bridge method, and injection of `PageScripts.main` (sentinel check). Run on demand and automatically after every engine swap; log the verdict. This is the direct, permanent answer to "your adblock isn't working" — it turns a user report into a self-diagnosis. Pair it with a one-tap "export diagnostics" (local log file) rather than hosted crash reporting, to stay consistent with the browser's privacy posture.

### 5.6 Lint policy

Decide per §4.4: `@RequiresApi(28)` on `FunkyText.wave()`, an explicit API-29 guard (or documented fallback) in `sslCertSha256`, `values-v27` split for the nav-bar attribute — or a checked-in lint baseline with a rule that CI fails only on *new* findings. detekt can follow with the same baseline approach; ktlint is not recommended (formatting value only).

---

## 6. What would not have helped

- **An LSP setup** — every defect above compiles. Editor tooling improves refactor safety; it observes none of the Kotlin↔JS, asset, JNI, or WebView boundaries where these failures live.
- **A skill by itself** — guidance without a deterministic script behind it. Skills amplify checks that exist; they are not checks.
- **More pure-logic unit tests alone** — the existing 88 already cover that layer well. The failures are in glue code JVM tests cannot reach.
- **A hosted crash reporter by itself** — silent non-function produces no crash to report.
- **ktlint/formatters** — orthogonal to correctness.

## 7. Bottom line

The browser's problem is not a missing plugin; it is missing *observation points*: nothing watches the boundaries where failures actually occur, and nothing runs automatically. The minimal effective set is a CI gate, loud failures on three load paths, one bridge-contract script, one local-page smoke test, and one health page — in that order. Each is small; together they convert "a user eventually notices more ads than Brave" into "the build, or the browser itself, says so first."
