/* body.js - an EOS R beside the page: Filmback itself, web/cam.c, with a card in memory.
 *
 * In:  { on: films, sample }        switched on, with these on the card
 *      { film: text }               the film on the bench, as YOURFILM.FLM
 *      { open } { key, x, y } { shoot: url } { take: true }
 * Out: { picture } { state: ... } { prints }
 *
 * While it develops, the camera's code waits as it does on the camera, and hears buttons
 * meanwhile. That needs a browser that can stop a program in the middle. In one that can't,
 * it develops as quickly as it is able to.
 *
 * GPL-2.0-or-later. Part of Filmback. */
const load = async (rest) => (await WebAssembly.instantiate(await (await fetch(new URL("engine.wasm", import.meta.url))).arrayBuffer(), { page: { now: () => performance.now(), rest } })).instance.exports;

const W = 1024, H = 682, stops = typeof WebAssembly.Suspending === "function" && typeof WebAssembly.promising === "function";
const nap = (ms) => new Promise((r) => setTimeout(r, ms));
const core = await load(stops ? new WebAssembly.Suspending(async (ms) => { send(); await nap(ms); }) : () => send());
const round = stops ? WebAssembly.promising(core.cam_round) : core.cam_round;
const enc = new TextEncoder(), dec = new TextDecoder();
const mem = () => new Uint8Array(core.memory.buffer);
/* for things that go in: always the same place, made larger when it has to be */
let roomAt = 0, room = 0;
const put = (b) => { if (b.length + 1 > room) { room = b.length + 65536; roomAt = core.lab_room(room); } mem().set(b, roomAt); mem()[roomAt + b.length] = 0; return roomAt; };
const pathAt = core.lab_room(64), path = (s) => { const b = enc.encode(s); mem().set(b, pathAt); mem()[pathAt + b.length] = 0; return pathAt; };
const text = (at) => { const m = mem(); let e = at; while (m[e]) e++; return dec.decode(m.subarray(at, e)); };
const file = (name, b) => core.cam_file(path(name), put(b), b.length);

let last = "", sent = 0;
function send(all) {
  const t = performance.now();
  if (all || t - sent >= 30) {
    const at = core.cam_picture();
    if (at) { sent = t; const px = mem().slice(at, at + W * H * 4); postMessage({ picture: px.buffer }, [px.buffer]); }
  }
  const state = { open: !!core.cam_is_open(), is: core.cam_frame(), of: core.cam_frames(), film: text(core.cam_film()), develops: !!core.cam_develops() };
  if (JSON.stringify(state) !== last) { last = JSON.stringify(state); postMessage({ state }); }
}

/* What was asked for happens between two rounds, one after the other. */
const todo = [], later = [];             /* later: once nothing is left to do */
let running = false, wake = null;
async function run() {
  if (running) return;
  running = true;
  for (;;) {
    while (todo.length) await todo.shift()();
    if (!core.cam_is_open()) break;
    const busy = await round();
    send(!busy);
    if (!busy && later.length) { later.shift()(); continue; }
    await (busy ? nap(0) : new Promise((r) => { const t = setTimeout(r, 40); wake = () => { clearTimeout(t); r(); }; }));
  }
  running = false; send(true);
}
const ask = (fn) => { todo.push(fn); if (wake) wake(); run(); };

const raws = new Map();
async function shoot(url) {
  if (!raws.has(url)) raws.set(url, new Uint8Array(await (await fetch(url)).arrayBuffer()));
  const b = raws.get(url);
  core.cam_shoot(put(b), b.length);
  postMessage({ taken: { is: core.cam_frame(), of: core.cam_frames(), ready: core.cam_ready() } });
}

function prints() {
  const out = [];
  for (let n = 0; ; n++) {
    const p = text(core.cam_print(n)); if (!p) break;
    const size = core.cam_size(path(p)), at = put(new Uint8Array(size)), got = core.cam_read(path(p), at, size);
    if (got === size) out.push({ name: p.replace(/^B:\/(DCIM\/)?/, ""), blob: new Blob([mem().slice(at, at + size)], { type: "image/jpeg" }) });
  }
  postMessage({ prints: out });
}

onmessage = ({ data: d }) => {
  if (d.on) ask(() => { for (const f of d.on) file("B:/FILMBACK/FILMS/" + f.name, enc.encode(f.text)); file("B:/FILMBACK/SAMPLE.NEG", new Uint8Array(d.sample)); const t = new Date(); core.cam_on(((t.getFullYear() - 2000) << 9) | ((t.getMonth() + 1) << 5) | t.getDate()); });
  else if (d.film) ask(() => { file("B:/FILMBACK/FILMS/YOURFILM.FLM", enc.encode(d.film)); core.cam_new_films(); });
  else if (d.open !== undefined) ask(() => { if (core.cam_is_open()) core.cam_close(); else core.cam_open(d.open); });
  else if (d.shoot) { core.cam_hurry(); ask(() => shoot(d.shoot)); }
  else if (d.take) ask(prints);
  else if (d.then) later.push(() => core.cam_key(d.key, 0, 0));
  else if (d.key) { core.cam_key(d.key, d.x || 0, d.y || 0); if (wake) wake(); }
};
postMessage({ ready: true, stops });
