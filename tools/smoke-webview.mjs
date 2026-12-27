#!/usr/bin/env node
/**
 * OSIRIS WebView smoke test (zero-dependency Node 22+ script).
 *
 * Verifies against a running debug install (`app.ember.browser.dev`):
 *   1. `app/src/main/assets/adblock-resources.json` parses and has resources > 0.
 *   2. WebView DevTools socket is reachable over adb forward.
 *   3. Internal bridges (__emberAb, __emberMedia, __emberScroll, __emberFocus) are NOT leaked on window.
 *   4. No OSIRIS fatal crash or [OSIRIS-JS] errors in Logcat.
 *
 * Usage:
 *   node tools/smoke-webview.mjs [--serial <adb-serial>] [--pkg app.ember.browser.dev]
 */
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const args = process.argv.slice(2);
const opt = (flag, def) => {
  const i = args.indexOf(flag);
  return i >= 0 && args[i + 1] ? args[i + 1] : def;
};
const SERIAL = opt("--serial", "");
const PKG = opt("--pkg", "app.ember.browser.dev");
const PORT = 9333;

const adb = (...a) =>
  execFileSync("adb", SERIAL ? ["-s", SERIAL, ...a] : a, { encoding: "utf8" }).trim();

const fails = [];
const ok = (msg) => console.log(`  OK    ${msg}`);
const fail = (msg) => {
  fails.push(msg);
  console.error(`  FAIL  ${msg}`);
};

// 1. Validate local adblock-resources.json asset
try {
  const resPath = path.join(ROOT, "app/src/main/assets/adblock-resources.json");
  const raw = fs.readFileSync(resPath, "utf8");
  const parsed = JSON.parse(raw);
  const count = Array.isArray(parsed) ? parsed.length : Object.keys(parsed).length;
  if (count <= 0) fail("adblock-resources.json parsed but has 0 entries");
  else ok(`adblock-resources.json valid (${count} entries)`);
} catch (e) {
  fail(`adblock-resources.json check failed: ${e.message}`);
}

// 2. Attach to debug WebView via CDP
let forwarded = false;
try {
  let pid = "";
  try {
    pid = adb("shell", "pidof", PKG);
  } catch {
    fail(`process ${PKG} is not running (launch it first)`);
  }
  if (pid) {
    pid = pid.split(/\s+/)[0];
    adb("forward", `tcp:${PORT}`, `localabstract:webview_devtools_remote_${pid}`);
    forwarded = true;

    const resp = await fetch(`http://127.0.0.1:${PORT}/json/list`, {
      signal: AbortSignal.timeout(4000),
    });
    const targets = await resp.json();
    const pages = targets.filter((t) => t.type === "page" && t.webSocketDebuggerUrl);
    if (pages.length === 0) {
      fail(`no inspectable WebView page targets found for ${PKG} (pid ${pid})`);
    } else {
      ok(`connected to WebView CDP (${pages.length} page target(s), pid ${pid})`);
      const target = pages.find((t) => /^https?:/.test(t.url)) || pages[0];
      const ws = new WebSocket(target.webSocketDebuggerUrl);
      await new Promise((resolve, reject) => {
        ws.addEventListener("open", resolve, { once: true });
        ws.addEventListener("error", reject, { once: true });
      });

      const leaked = await new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error("CDP eval timeout")), 5000);
        ws.addEventListener("message", (ev) => {
          const msg = JSON.parse(String(ev.data));
          if (msg.id === 1) {
            clearTimeout(timer);
            resolve(msg.result?.result?.value);
          }
        });
        ws.send(
          JSON.stringify({
            id: 1,
            method: "Runtime.evaluate",
            params: {
              expression:
                "['__emberAb','__emberMedia','__emberScroll','__emberFocus'].filter(k => k in window)",
              returnByValue: true,
            },
          })
        );
      });
      ws.close();

      if (Array.isArray(leaked) && leaked.length === 0) {
        ok(`no internal bridges leaked on window (${target.url || "about:blank"})`);
      } else {
        fail(`internal bridges leaked on window: ${JSON.stringify(leaked)}`);
      }
    }
  }
} catch (e) {
  fail(`CDP smoke check failed: ${e.message}`);
} finally {
  if (forwarded) {
    try {
      adb("forward", "--remove", `tcp:${PORT}`);
    } catch {
      // ignore cleanup errors
    }
  }
}

// 3. Check Logcat for OSIRIS crashes & [OSIRIS-JS] errors
try {
  const crash = adb("logcat", "-d", "-b", "crash");
  if (crash.includes(`Process: ${PKG}`)) fail(`fatal crash found for ${PKG} in logcat -b crash`);
  else ok(`no fatal crashes for ${PKG} in logcat -b crash`);

  const jsLog = adb("logcat", "-d", "-s", "OSIRIS-JS:W");
  const jsLines = jsLog
    .split("\n")
    .filter((l) => l.includes("OSIRIS-JS") && !l.includes("beginning of"));
  if (jsLines.length > 0) {
    fail(`[OSIRIS-JS] reported ${jsLines.length} JS error(s):\n${jsLines.slice(-5).join("\n")}`);
  } else {
    ok("no [OSIRIS-JS] errors in logcat");
  }
} catch (e) {
  fail(`logcat check failed: ${e.message}`);
}

console.log(`\nSMOKE RESULT: ${fails.length === 0 ? "OK" : `FAIL (${fails.length})`}`);
process.exit(fails.length === 0 ? 0 : 1);
