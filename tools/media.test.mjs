// Run with node --test tools/media.test.mjs. Exercise the actual WebView watcher.
import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { readFileSync } from 'node:fs';
const script = readFileSync(new URL('../app/src/main/assets/media.js', import.meta.url), 'utf8');

function player() {
  const listeners = {}, states = [], timers = new Map();
  let now = 10000, id = 0, poll;
  const emit = type => listeners[type]({type, target: audio});
  class Media { pause() { this.paused = true; emit('pause'); } }
  const audio = Object.assign(new Media(), {currentTime: 5, duration: 90, readyState: 4, paused: false});
  const window = {}; window.top = window;
  vm.runInNewContext(script, {
    window, navigator: {}, HTMLMediaElement: Media, HTMLVideoElement: class extends Media {},
    document: {title: 'Song', querySelectorAll: () => [audio], addEventListener: (k, f) => listeners[k] = f},
    __emberToggleKey: 'control', __emberMedia: {state: (active, title, stalled) => states.push([active, stalled])},
    Date: {now: () => now}, setInterval: f => { poll = f; return 1; }, clearInterval() {},
    setTimeout(f, ms) { timers.set(++id, {f, ms}); return id; }, clearTimeout: key => timers.delete(key),
  });
  emit('playing');
  return {audio, states, emit, window, tick() { now += 2000; poll(); },
    fire(ms) { for (const [key, t] of timers) if (t.ms === ms) { timers.delete(key); t.f(); } }};
}
const playing = [true, false], buffering = [true, true], paused = [false, false];

test('waiting keeps playback active and canplay recovers without duplicate stalls', () => {
  const p = player(); p.audio.readyState = 2; p.emit('waiting'); p.fire(1500); p.tick();
  p.audio.readyState = 4; p.emit('canplay');
  assert.deepEqual(p.states, [playing, buffering, playing]);
});
test('frozen timeline without waiting event recovers on movement', () => {
  const p = player(); p.tick(); p.tick(); p.audio.currentTime++; p.tick();
  assert.deepEqual(p.states, [playing, buffering, playing]);
});
test('explicit pause during a background stall wins over late canplay', () => {
  const p = player(); p.window.controlh(true); p.audio.readyState = 2; p.tick();
  p.window.controla('pause'); p.emit('canplay'); p.tick();
  assert.deepEqual(p.states, [playing, buffering, paused]);
});
test('short stall clears pending timer', () => {
  const p = player(); p.emit('stalled'); p.emit('playing'); p.fire(1500);
  assert.deepEqual(p.states, [playing, playing]);
});
test('silent stop during buffering releases playback', () => {
  const p = player(); p.audio.readyState = 2; p.tick(); p.audio.paused = true; p.tick();
  assert.deepEqual(p.states, [playing, buffering, paused]);
});
