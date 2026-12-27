#!/usr/bin/env python3
"""OSIRIS detect-only audit.

Finds classes of bugs that compile fine and fail silently at runtime:
  1. JS -> Kotlin bridge contract breaks (JS calls a method a registered
     bridge class does not expose, per activity).
  2. Referenced asset files that do not exist.
  3. JS syntax errors (node --check, when node is available).
  4. Silent-swallow patterns (runCatching/catch with no log) - WARNING.
  5. Empty JS catches - WARNING.
  6. Test/CI/lint inventory - INFO.

Exit code 1 iff any FAIL. This tool reports; it never fixes app code.
Run:  sh tools/audit.sh          (or: python3 tools/audit.py)
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAIN = ROOT / "app/src/main/java/app/ember/browser"
ASSETS = ROOT / "app/src/main/assets"

fails, warns, infos = [], [], []


def fail(msg):
    fails.append(msg)


def warn(msg):
    warns.append(msg)


def info(msg):
    infos.append(msg)


def read(p):
    return Path(p).read_text(errors="replace")


# ---------------------------------------------------------------- bridges
def bridge_methods(class_file, class_name):
    """@JavascriptInterface method names inside `class_name` in class_file."""
    text = read(class_file)
    m = re.search(r"\bclass\s+" + re.escape(class_name) + r"\b", text)
    if not m:
        return None
    tail = text[m.start():]
    # cut at the next sibling class declaration at any nesting after ours
    nxt = re.search(r"\n\s{4,}(?:private\s+|internal\s+)?(?:inner\s+)?class\s+\w+", tail[10:])
    body = tail[: 10 + nxt.start()] if nxt else tail
    return re.findall(r"@JavascriptInterface\s*(?:\n\s*)?(?:override\s+)?fun\s+(\w+)", body)


# slot -> {activity_file_label: (file, class)}
# Resolved from addJavascriptInterface(...) registrations in the Kotlin sources.
def registered_bridges():
    slots = {}  # slot -> list of (activity_label, file, class_name)
    for kt in MAIN.rglob("*.kt"):
        for line in read(kt).splitlines():
            m = re.search(r"addJavascriptInterface\(\s*([A-Za-z0-9_.]+)\(", line)
            s = re.search(r"PageScripts\.(\w+)\s*\)\s*$", line.strip())
            if m and s:
                expr, slot = m.group(1), s.group(1)
                cls = expr.split(".")[-1]
                owner_file = kt
                if expr.startswith("Adblock."):
                    owner_file = MAIN / "adblock/Adblock.kt"
                elif expr.startswith("downloads."):
                    owner_file = MAIN / "Downloads.kt"
                slots.setdefault(slot, []).append((kt.name, owner_file, cls))
    return slots


SLOTS = registered_bridges()

# JS call sites: (file, slot, receiver_regex, label)
# Receivers are the closure aliases defined in PageScripts.kt / the files.
CALL_SITES = [
    (ASSETS / "cosmetic.js", "AB", r"\bab\.(\w+)\s*\(", "ab.* (cosmetic.js)"),
    (ASSETS / "media.js", "MEDIA", r"\bbridge\.(\w+)\s*\(", "bridge.* (media.js)"),
    (ASSETS / "scroll.js", "SCROLL", r"__emberScroll\.(\w+)", "__emberScroll.* (scroll.js)"),
    (ASSETS / "focus.js", "FOCUS", r"__emberFocus\.(\w+)", "__emberFocus.* (focus.js)"),
    (ASSETS / "home.html", "HOME", r"\bB\.(\w+)", "B.* (__emberHome, home.html)"),
    (MAIN / "Downloads.kt", "DL", r"\bB\.(begin|chunk|end)\s*\(", "B.* (Downloads.kt injected JS)"),
    (MAIN / "Downloads.kt", "DL", r"\$b\.(fail)\s*\(", "$b.fail (Downloads.kt injected JS)"),
]


def guarded(line, recv, method):
    """True if the same line existence-guards this call: `x.m && x.m(` / `x.m)` check."""
    return bool(re.search(re.escape(recv) + r"\." + method + r"\b(?!\s*\()", line)) or \
        bool(re.search(re.escape(recv) + r"\." + method + r"\s*&&", line))


def check_bridge_contracts():
    called = {}  # (slot, method) -> set of call-site labels
    for path, slot, rx, label in CALL_SITES:
        if not path.exists():
            fail(f"call-site file missing: {path.relative_to(ROOT)}")
            continue
        for lineno, line in enumerate(read(path).splitlines(), 1):
            if line.lstrip().startswith("//") or line.lstrip().startswith("<!--"):
                continue  # documentation mentions a method; it does not call it
            for method in re.findall(rx, line):
                called.setdefault((slot, method), set()).add(f"{label} line {lineno}")
                for activity, owner_file, cls in SLOTS.get(slot, []):
                    methods = bridge_methods(owner_file, cls)
                    if methods is None:
                        fail(f"{slot}: bridge class {cls} not found in {owner_file.name}")
                    elif method not in methods:
                        is_guarded = guarded(line, line.split(".")[0].strip().lstrip("({}&|! "), method) \
                            if "." in line else False
                        tag = "guarded-optional" if is_guarded else "UNGUARDED"
                        msg = (f"{slot} bridge: JS calls {method}() ({label}:{lineno}) but "
                               f"{cls} in {activity} does not expose it [{tag}]")
                        (info if is_guarded else fail)(msg)
    # dead bridge methods: exposed but never called from any JS
    for slot, regs in SLOTS.items():
        for activity, owner_file, cls in regs:
            for method in bridge_methods(owner_file, cls) or []:
                if (slot, method) not in called:
                    warn(f"{slot}: dead @JavascriptInterface {cls}.{method}() in {activity} "
                         f"(registered, never called from JS)")
    # slots called but registered nowhere
    for (slot, _m) in called:
        if slot not in SLOTS:
            fail(f"{slot}: JS calls this bridge but no addJavascriptInterface registers it")


# ---------------------------------------------------------------- assets
def check_assets():
    referenced = set()
    for kt in [MAIN / "PageScripts.kt", MAIN / "adblock/Adblock.kt"]:
        for name in re.findall(r'''(?:asset|assets\.open)\("([^"]+)"\)''', read(kt)):
            referenced.add(name)
            if not (ASSETS / name).exists():
                fail(f"asset referenced in {kt.name} but missing: assets/{name}")
    info(f"assets referenced from Kotlin: {sorted(referenced)}")


# ---------------------------------------------------------------- JS syntax
def check_js_syntax():
    files = sorted(ASSETS.glob("*.js"))
    js_fails = 0
    for f in files:
        r = subprocess.run(["node", "--check", str(f)], capture_output=True, text=True)
        if r.returncode != 0:
            js_fails += 1
            fail(f"JS syntax error in {f.name}: {r.stderr.strip().splitlines()[:2]}")
    info(f"node --check: {len(files)} JS files {'OK' if js_fails == 0 else f'{js_fails} FAILED'}")


# ---------------------------------------------------------------- silent swallows
CRITICAL = ("adblock/Adblock.kt", "Downloads.kt", "PageScripts.kt",
            "ext/Extensions.kt", "BrowserActivity.kt", "WebAppActivity.kt")


def check_silent_swallows():
    total_catch = total_log = 0
    for kt in sorted(MAIN.rglob("*.kt")):
        text = read(kt)
        rel = str(kt.relative_to(MAIN))
        total_log += len(re.findall(r"\bLog\.[a-z]\(", text))
        hits = [ln for ln, line in enumerate(text.splitlines(), 1)
                if re.search(r"\.getOrNull\(\)|\.getOrDefault\(|\.getOrElse\(|catch\s*\(", line)]
        total_catch += len(hits)
        if rel in CRITICAL:
            for ln in hits:
                line = text.splitlines()[ln - 1]
                if "?: return" in line or "?:" in line and "return" in line:
                    warn(f"silent-swallow candidate {rel}:{ln}: {line.strip()[:110]}")
    warn(f"Kotlin swallow-style sites (getOrNull/getOrDefault/catch): {total_catch} "
         f"vs Log.* calls: {total_log} (app-wide)")
    # empty JS catches hide bridge failures
    for f in sorted(ASSETS.glob("*.js")):
        for ln, line in enumerate(read(f).splitlines(), 1):
            if re.search(r"catch\s*\([^)]*\)\s*\{\s*\}", line):
                warn(f"empty JS catch {f.name}:{ln}: {line.strip()[:110]}")


# ---------------------------------------------------------------- inventory
def check_inventory():
    tests = sum(len(re.findall(r"@Test\b", read(p))) for p in (ROOT / "app/src/test").rglob("*.kt")) \
        if (ROOT / "app/src/test").exists() else 0
    info(f"Kotlin unit tests (@Test): {tests}")
    info(f"instrumented tests (app/src/androidTest): "
         f"{'present' if (ROOT/'app/src/androidTest').exists() else 'ABSENT'}")
    rust = read(ROOT / "rust/adblock-jni/src/lib.rs")
    info(f"Rust tests (#[test]): {len(re.findall(r'#\[test\]', rust))}")
    info(f"CI workflows (.github/workflows): "
         f"{'present' if (ROOT/'.github/workflows').exists() else 'ABSENT'}")
    for cfg in ("detekt.yml", ".detekt.yml", "config/detekt/detekt.yml", ".ktlint", "lint.xml"):
        if not (ROOT / cfg).exists():
            info(f"static-analysis config {cfg}: ABSENT")


def main():
    check_bridge_contracts()
    check_assets()
    check_js_syntax()
    check_silent_swallows()
    check_inventory()
    print("== OSIRIS detect-only audit ==")
    print(f"\nFAIL ({len(fails)}):")
    for m in fails:
        print(f"  FAIL  {m}")
    print(f"\nWARN ({len(warns)}):")
    for m in warns:
        print(f"  WARN  {m}")
    print(f"\nINFO ({len(infos)}):")
    for m in infos:
        print(f"  INFO  {m}")
    print(f"\nRESULT: {'FAIL' if fails else 'OK'} "
          f"({len(fails)} fail, {len(warns)} warn, {len(infos)} info)")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
