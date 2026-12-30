/* lab.js - the Film Lab's page: choose a film, add photos, take the prints.
 * And make films of your own.
 *
 *     recipe.js    a film as an object and as text
 *     can.js       its cartridge
 *     controls.js  knobs, curves, wheel, pads
 *     cameras.js   which cameras there are
 *     engine.js    a camera's own engine
 *     worker.js    the same beside the page, for prints and whole rolls
 *     roll.js      finding photos, the workers, and the zip
 *     exif.js      which camera made a raw, and the notes in a print
 *     cameras/     what each camera brings along: its engine and its screen
 *
 * GPL-2.0-or-later. Part of Filmback. */
import { blank, read, write, fileName, toLink, fromLink, KINDS, HUES } from "./recipe.js?1251319482";
import { engine, SMALLEST } from "./engine.js?1251319482";
import { CAMERAS, FIRST } from "./cameras.js?1251319482";
import { labelOf, drawCan } from "./can.js?1251319482";
import { el, sheet, drag, clamp, knob, curves, wheel, tint, pad } from "./controls.js?1251319482";
import { work, forget, gather, sift, about, zip, crcOf, isFilm } from "./roll.js?1251319482";

const $ = (id) => document.getElementById(id);
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
const hex = (c) => "#" + c.map((v) => Math.round(v).toString(16).padStart(2, "0")).join("");
const unhex = (s) => [1, 3, 5].map((i) => parseInt(s.slice(i, i + 2), 16));
const stored = (k) => { try { return localStorage.getItem(k); } catch { return null; } };
const store = (k, v) => { try { localStorage.setItem(k, v); } catch { /* then not */ } };

let film = blank();                     // the one on the bench
let shelf = [];                         // { file, text, film, label }
const past = [], future = [];
let making = false, trying = false;     // the page is at "Make a film", at "Try the camera"

/* ------------------------------------------------------------ the engines
 * eng is the one for the photo on the table: a raw's own camera, or the one that finished
 * pictures are printed like. cam draws the cartridges, always the same one: the cameras'
 * drawings differ a little. */

const engines = new Map();
const engineOf = (id) => { if (!engines.has(id)) engines.set(id, engine(CAMERAS[id]).then((e) => { e.scratchAt = e.core.lab_room(900 * 700 * 4); e.core.lab_keep(); return e; })); return engines.get(id); };
const nameOf = (id) => CAMERAS[id].name;

async function boot() {
  const names = (await (await fetch("films/list.txt")).text()).split(/\s+/).filter(Boolean);
  const texts = await Promise.all(names.map(async (n) => (await fetch("films/" + n)).text()));
  shelf = names.map((file, i) => ({ file, text: texts[i], film: read(texts[i]) }));
}

function shelfFiles() {
  const names = ["YOURFILM.FLM", ...shelf.map((s) => s.file)];
  return [{ name: "ORDER.TXT", text: names.join("\n") + "\n" }, ...shelf.filter((s) => s.file !== "PLAIN.FLM").map((s) => ({ name: s.file, text: s.text }))];
}

/* ------------------------------------------------------------ the settings
 * The camera's, for all prints. */

const opt = { wb: 0, even: 0, grain: true, glow: true, stamp: 0, small: 0, size: 0, like: null };
try { Object.assign(opt, JSON.parse(stored("prints") || "{}")); } catch { /* as they are */ }
/* Which camera finished pictures are printed like: the one that was chosen, or that of the raws
 * that were here first, or the one a link asks for. */
let like = [opt.like, new URLSearchParams(location.search).get("camera"), FIRST].find((id) => id && CAMERAS[id]);
const cameraFor = (p) => (p.raw ? p.camera : like);
let [eng, cam] = await Promise.all([engineOf(like), engine(CAMERAS[FIRST])]);

const looks = () => (making ? {} : opt);                // the knobs show the film as it is
const ev100 = (p) => Math.trunc((p.ev * 100) / 3);

/* The plain print that films are put on. If the light is to be the film's, it
 * has to know which. */
const plainText = () => `NAME Plain\n${opt.wb && film.wb ? "WB " + film.wb + "\n" : ""}`;

/* -------------------------------------------------------------- the photo */

const after = $("after"), ghost = el("canvas"), before = $("before"), loupe = $("loupe"), print = $("print");
ghost.style.cssText = "opacity: 0; pointer-events: none"; after.after(ghost);
let W = 0, H = 0, base = null, big = 3, large = null, now = null, evIs = 0, meter = 0;
let inAt, outAt, loupeAt;
const LOUPE = 640;

/* bitmap: a plain print, e: the engine for it. Shown at 1400 across; the loupe has all of it. A raw's comes
 * twice: small, which takes a moment, and then with every dot, for the loupe. */
function lay(bitmap, p, ev, e) {
  eng = e;
  const side = Math.max(bitmap.width, bitmap.height), k = SMALLEST / side;
  W = Math.round(bitmap.width * k); H = Math.round(bitmap.height * k);
  for (const c of [after, ghost, before]) { c.width = W; c.height = H; }
  const g = before.getContext("2d", { willReadFrequently: true }); g.imageSmoothingQuality = "high"; g.drawImage(bitmap, 0, 0, W, H);
  base = g.getImageData(0, 0, W, H); evIs = ev; big = eng.bigness(W, H);
  enlarge(bitmap);
  print.style.aspectRatio = `${W} / ${H}`; $("frame").classList.toggle("tall", H > W);
  eng.core.lab_clear(); inAt = eng.core.lab_room(W * H * 4); outAt = eng.core.lab_room(W * H * 4); loupeAt = eng.core.lab_room(LOUPE * LOUPE * 4);
  eng.memory().set(base.data, inAt);
  meter = p.raw ? 0 : eng.core.lab_meter(inAt, W, H);
}

/* A phone or a tablet has no room for a canvas of 30 million dots. */
const MOST = matchMedia("(pointer: coarse)").matches ? 12e6 : 40e6;
function enlarge(bitmap) {
  const side = Math.max(bitmap.width, bitmap.height), q = Math.min(1, (big * Math.max(W, H)) / side, Math.sqrt(MOST / (bitmap.width * bitmap.height)));
  large = document.createElement("canvas"); large.width = Math.round(bitmap.width * q); large.height = Math.round(bitmap.height * q);
  large.getContext("2d").drawImage(bitmap, 0, 0, large.width, large.height); bitmap.close();
}

/* What a finished picture still needs, and what a raw's plain print was not
 * made with yet. */
const view = (more) => ({ ev: ev100(now) - evIs + (!now.raw && opt.even ? meter : 0), big, all: [W * big, H * big], date: now.date, turned: now.turned, seed: now.seed, ...more });

let histogram = null;
function render() {
  if (!base) return;
  eng.film(write(film));
  eng.memory().copyWithin(outAt, inAt, inAt + W * H * 4);
  eng.expose(outAt, W, H, looks(), view({ light: true }));
  const im = eng.pixels(outAt, W, H);
  after.getContext("2d").putImageData(im, 0, 0);
  if (!making) return;
  const h = new Float32Array(64); let top = 1;
  for (let i = 0; i < im.data.length; i += 4 * 13) h[(im.data[i] * 77 + im.data[i + 1] * 150 + im.data[i + 2] * 29) >> 10]++;
  for (let i = 1; i < 63; i++) top = Math.max(top, h[i]);
  histogram = Array.from(h, (v) => Math.min(1, v / top));
}

let queued = 0;
function soon() { if (!queued) queued = requestAnimationFrame(() => { queued = 0; render(); widgets.forEach((w) => w.live && w.draw()); }); }

/* From one film to another: the old finished print fades into the new finished
 * print, and nothing else is ever on the screen. Who clicks on in the middle of
 * it goes on from what is there. */
let fading = null;
function swap() {
  if (calm || !base) { changedAll(true); return; }
  const left = fading ? +getComputedStyle(ghost).opacity : 0, was = document.createElement("canvas"), g = was.getContext("2d");
  was.width = W; was.height = H; g.drawImage(after, 0, 0);
  if (left) { g.globalAlpha = left; g.drawImage(ghost, 0, 0); }
  still();
  ghost.getContext("2d").drawImage(was, 0, 0);
  changedAll(true);
  const f = fading = ghost.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 200 });
  f.onfinish = () => { if (fading === f) fading = null; };
}
function still() { if (fading) fading.cancel(); fading = null; }

function say(t) { $("say").textContent = t; }
function toast(t) { const b = $("toast"); b.textContent = t; b.classList.add("on"); clearTimeout(toast.t); toast.t = setTimeout(() => b.classList.remove("on"), 3200); }
const save = (blob, name) => phone.save(blob, name);

/* before and after */
let cut = 0;
function split(v) { cut = clamp(v, 0, 1); before.style.clipPath = `inset(0 ${100 - cut * 100}% 0 0)`; $("split").style.left = cut * 100 + "%"; $("split").setAttribute("aria-valuenow", Math.round(cut * 100)); }
drag($("split"), (x, y, first, e) => { const r = print.getBoundingClientRect(); split((e.clientX - r.left) / r.width); });
$("split").addEventListener("keydown", (e) => { const k = { ArrowLeft: -0.05, ArrowRight: 0.05 }[e.key]; if (k) { e.preventDefault(); e.stopPropagation(); split(cut + k); } });

/* The loupe: one dot of the finished print, one dot of the screen. Grain and
 * glow belong to the print and stay where they are when the loupe moves. */
function look(x, y) {
  const S = loupe.clientWidth || 220, r = print.getBoundingClientRect(), n = Math.min(LOUPE, Math.round(S * Math.min(window.devicePixelRatio || 1, 2)));
  if (loupe.width !== n) loupe.width = loupe.height = n;
  const at = (v, all, dots) => Math.round(clamp((v / all) * dots - n / 2, 0, dots - n));
  const x0 = at(x, r.width, W * big), y0 = at(y, r.height, H * big), q = large.width / (W * big);
  const g = loupe.getContext("2d", { willReadFrequently: true }); g.imageSmoothingQuality = "high";
  g.drawImage(large, x0 * q, y0 * q, n * q, n * q, 0, 0, n, n);
  eng.memory().set(g.getImageData(0, 0, n, n).data, loupeAt);
  eng.expose(loupeAt, n, n, looks(), view({ x0, y0, big: 1 }));
  g.putImageData(eng.pixels(loupeAt, n, n), 0, 0);
  loupe.style.transform = `translate(${x - S / 2}px, ${y - S / 2}px)`;
}
let looking = 0;
print.addEventListener("pointerdown", (e) => { if (e.target.closest(".split") || !base) return; const r = print.getBoundingClientRect(); looking = 1; loupe.classList.add("on"); print.setPointerCapture(e.pointerId); look(e.clientX - r.left, e.clientY - r.top); });
print.addEventListener("pointermove", (e) => { if (!looking) return; const r = print.getBoundingClientRect(); look(clamp(e.clientX - r.left, 0, r.width), clamp(e.clientY - r.top, 0, r.height)); });
for (const n of ["pointerup", "pointercancel"]) print.addEventListener(n, () => { looking = 0; loupe.classList.remove("on"); });

/* ------------------------------------------------------------- the photos
 *
 * A photo: { name, file, raw, seed, ev: thirds of a stop, out: left out,
 * thumb: a small plain one, date, turned, cell }. The samples are photos too. */

const SAMPLES = [["cat", "Cat"], ["hall", "Concert hall"], ["flowers", "Flowers"], ["bridge", "Bridge at night"], ["coffee", "Coffee"], ["owl", "Owl"]];
const today = (() => { const d = new Date(), t = (v) => String(v).padStart(2, "0"); return `${d.getFullYear()}:${t(d.getMonth() + 1)}:${t(d.getDate())} 12:00:00`; })();
const samples = SAMPLES.map(([f, name], i) => ({ name, sample: f, seed: i + 7, ev: 0, out: false, date: today, turned: 0 }));
let photos = samples;
const own = () => photos !== samples, wanted = () => photos.filter((p) => !p.out && !p.bad);

const plains = new Map();               // the last few plain prints of raws
const quick = (p) => CAMERAS[p.camera].sizes.reduce((best, s, i, all) => (s.w < all[best].w ? i : best), 0);     // the smallest size its engine makes
async function plainOf(p, size = p.raw ? quick(p) : 0) {
  if (!p.raw) { if (!p.file) p.file = await (await fetch(`photos/${p.sample}.jpg`)).blob(); return { blob: p.file, ev: 0 }; }
  const o = { wb: opt.wb, even: opt.even, ev: ev100(p), size }, key = [p.id, plainText(), o.even, o.ev, size].join("|");
  let r = plains.get(key);
  if (!r) { r = { ...await work("plain", { camera: p.camera, file: p.file, text: plainText(), o }, true), ev: o.ev }; plains.set(key, r); if (plains.size > 12) plains.delete(plains.keys().next().value); }
  p.date = r.date; p.turned = r.turned;
  return r;
}

let showing = 0;
async function show(p, again) {
  const my = ++showing, slow = setTimeout(() => $("busy").classList.add("on"), again ? 600 : 150);
  if (!again) {
    aim = p; photos.forEach((q) => { q.cell.classList.toggle("on", q === p); q.cell.setAttribute("aria-selected", q === p); });
    p.cell.scrollIntoView({ block: "nearest", inline: "nearest" });
    controls();
  }
  try {
    const id = cameraFor(p), [r, e] = await Promise.all([plainOf(p), engineOf(id)]), bitmap = await createImageBitmap(r.blob);
    if (my !== showing) return;
    now = p; still(); lay(bitmap, p, r.ev, e); if (p.raw && quick(p)) allOf(p, my); if (!again) split(0); render(); paintAll();
    if (!again) { say(notice || claim(p)); notice = ""; }
  } catch (e) {
    if (my !== showing) return;
    p.bad = e.message; cellOf(p); controls(); say(`${p.name}: ${e.message}.`);
  } finally { clearTimeout(slow); if (my === showing) $("busy").classList.remove("on"); }
}
/* What a print of this one is. */
let notice = "";                        // something about the photos that just came, said once
function claim(p) {
  if (p.sample) return "";
  if (!p.raw) return photos.length > 1 ? "" : "A finished picture gets the film on top. A raw gets its camera's own print.";
  const c = CAMERAS[p.camera];
  return c.release ? `As Filmback ${c.release} on the ${c.name} prints it, dot for dot.` : `As the next Filmback on the ${c.name} prints it.`;
}
/* Every dot of it, once nobody has gone on to another one for a moment. */
async function allOf(p, my) {
  await wait(300); if (my !== showing) return;
  try { const r = await plainOf(p, 0), bitmap = await createImageBitmap(r.blob); if (my === showing) enlarge(bitmap); else bitmap.close(); } catch { /* the small one stays */ }
}
let aim = null;                         // the chosen one; `now` is the one that is there already

/* ---- the contact sheet */

async function thumbOf(p) {
  try {
    if (p.sample) {
      const b = await createImageBitmap(await (await fetch(`photos/small/${p.sample}.jpg`)).blob()), g = new OffscreenCanvas(b.width, b.height).getContext("2d"); g.drawImage(b, 0, 0);
      p.thumb = g.getImageData(0, 0, b.width, b.height);
    } else {
      const r = await work("look", { camera: cameraFor(p), file: p.file, raw: p.raw, text: plainText(), o: { wb: opt.wb, even: opt.even } });
      p.thumb = r.im; p.date = r.date || p.date; p.turned = r.turned;
    }
    if (!p.raw) { eng.memory().set(p.thumb.data, eng.scratchAt); p.meter = eng.core.lab_meter(eng.scratchAt, p.thumb.width, p.thumb.height); }
    sheetSoon();
  } catch (e) { if (e.message !== "stopped") { p.bad = e.message; cellOf(p); controls(); } }
}

/* Every small one on the film that is chosen, a few at a time. */
let sheetAt = 0, sheetTimer = 0;
function sheetSoon(ms = 0) { clearTimeout(sheetTimer); sheetAt = 0; sheetTimer = setTimeout(someThumbs, ms); }
const small = document.createElement("canvas");
function someThumbs() {
  eng.film(write(film)); const end = performance.now() + 10;
  while (sheetAt < photos.length && performance.now() < end) paintThumb(photos[sheetAt++]);
  if (sheetAt < photos.length) sheetTimer = setTimeout(someThumbs, 0);
}
function paintThumb(p) {
  if (!p.thumb || !p.cell) return;
  const { width: w, height: h, data } = p.thumb, c = p.cell.firstChild, g = c.getContext("2d");
  eng.memory().set(data, eng.scratchAt);
  const ev = ev100(p) + (!p.raw && opt.even ? p.meter || 0 : 0); if (ev) eng.core.lab_lighter(eng.scratchAt, w * h, ev);
  eng.core.lab_colors(eng.scratchAt, eng.scratchAt, w * h);
  small.width = w; small.height = h; small.getContext("2d").putImageData(eng.pixels(eng.scratchAt, w, h), 0, 0);
  const k = p.sample ? Math.max(c.width / w, c.height / h) : Math.min(c.width / w, c.height / h);
  g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, c.width, c.height); g.imageSmoothingQuality = "high";
  g.translate(c.width / 2, c.height / 2); g.scale(k, k); g.drawImage(small, -w / 2, -h / 2);
}

const THIRDS = ["", "\u2153", "\u2154"];
const thirds = (v) => (v ? (v > 0 ? "+" : "\u2212") + (Math.trunc(Math.abs(v) / 3) || "") + THIRDS[Math.abs(v) % 3] : "0");
const X = '<svg viewBox="0 0 60 40" aria-hidden="true"><path d="M5 6c14 9 33 19 50 29M54 4C40 14 20 26 6 36"/></svg>';
function cellOf(p) {
  if (!p.cell) {
    p.cell = el("button", "cell"); p.cell.type = "button"; p.cell.setAttribute("role", "option");
    const c = el("canvas"); c.width = 216; c.height = 144;
    p.cell.append(c, el("span", "no"), el("span", "mark")); p.cell.insertAdjacentHTML("beforeend", X);
    p.cell.onclick = () => { if (aim !== p) show(p); };
    p.cell.ondblclick = () => { if (own() && photos.length > 1) leave(p); };
  }
  p.cell.children[1].textContent = p.sample ? "" : photos.indexOf(p) + 1;
  p.cell.children[2].textContent = p.bad ? "no print" : p.ev ? thirds(p.ev) : "";
  p.cell.title = p.name + (p.bad ? ": " + p.bad : ""); p.cell.setAttribute("aria-label", p.name + (p.out ? ", left out" : ""));
  p.cell.classList.toggle("out", p.out); p.cell.classList.toggle("bad", !!p.bad); p.cell.classList.toggle("done", !!p.done);
}
function layOut() {
  const box = $("photos"); box.classList.toggle("sheet", own()); box.replaceChildren(...photos.map((p) => { cellOf(p); return p.cell; }));
  $("clear").hidden = !own(); $("add").textContent = own() ? "Add more" : "Add photos";
}

let ids = 0;
async function add(files) {
  const all = await sift(files), found = all.photos; let at = photos.length;
  if (!found.length) { const why = about(all); if (why) say(why); else toast(files.length ? "There are no photos in there." : "That can't be read."); return; }
  if (working) { toast("Wait until this roll is done, or stop it."); return; }
  const first = found.find((f) => f.raw); if (first && !opt.like) like = first.camera;
  if (!own()) { photos = []; at = 0; }
  const have = new Set(photos.map((p) => p.name + p.file.size + p.file.lastModified));
  for (const f of found) if (!have.has(f.name + f.file.size + f.file.lastModified)) photos.push({ ...f, id: ++ids, ev: 0, out: false, date: "", turned: 0 });
  notice = [photos.length > 1 ? `${photos.length} photos.` : "", about(all)].filter(Boolean).join(" ");
  layOut(); if (at < photos.length) show(photos[at]); say(notice);
  photos.slice(at).forEach(thumbOf);
}
$("clear").onclick = () => { if (working) return; forget("look"); photos = samples; plains.clear(); layOut(); sheetSoon(); say(""); $("result").textContent = ""; show(samples[0]); };
$("add").onclick = () => $("pick").click(); $("folder").onclick = () => $("pickfolder").click();

function leave(p) { p.out = !p.out; p.done = false; cellOf(p); controls(); }
function lighter(p, by) { const v = clamp(p.ev + by, -6, 6); if (v === p.ev) return; setEv(p, v); controls(); if (now === p) { still(); render(); again(); } }
function setEv(p, v) { p.ev = v; p.done = false; cellOf(p); eng.film(write(film)); paintThumb(p); }
/* A raw is developed anew for it: there is more in it than in its plain print. */
let later = 0;
function again() { clearTimeout(later); if (aim && aim.raw) later = setTimeout(() => show(aim, true), 350); }

/* ------------------------------------------------------------- the prints */

let working = null;
const plural = (n, w) => `${n} ${w}${n === 1 ? "" : "s"}`;

function controls() {
  const p = aim, many = own() && photos.length > 1, n = wanted().length; if (!p) return;
  $("who").textContent = p.name; $("ev").textContent = thirds(p.ev); $("darker").disabled = p.ev <= -6; $("lighter").disabled = p.ev >= 6;
  $("skip").hidden = !many; $("skip").textContent = p.out ? "Take it back in" : "Leave it out";
  $("all").hidden = !many || photos.every((q) => q.ev === p.ev);
  const go = $("print-go"); go.classList.toggle("stop", !!working); go.disabled = working ? working.stop : many ? !n : !!p.bad;
  go.textContent = working ? "Stop" : many ? `Develop ${plural(n, "photo")}` : "Save this print";
  rows();
  $("print-one").hidden = !many || !!working; $("print-one").disabled = !!p.bad; $("print-one").textContent = "Only this one";
  $("print-folder").hidden = !many || !!working || true; $("print-folder").disabled = !n; $("print-folder").textContent = "Into a folder";
}
{ const b = el("button", "quiet"); b.id = "all"; b.type = "button"; b.textContent = "The same for all"; b.onclick = () => { photos.forEach((q) => setEv(q, aim.ev)); controls(); }; $("one").append(b); }
$("darker").onclick = () => lighter(aim, -1); $("lighter").onclick = () => lighter(aim, 1); $("skip").onclick = () => leave(aim);

/* A size is its place in the camera's list, which is the engine's number for it. The largest comes first here. */
const sizes = Object.values(CAMERAS).map((c) => c.sizes).reduce((a, b) => (b.length > a.length ? b : a)), bySize = sizes.map((s, i) => [i, s.name]).sort((a, b) => sizes[b[0]].w - sizes[a[0]].w);
const SETTINGS = [
  ["Print like", "like", Object.keys(CAMERAS).map((id) => [id, nameOf(id)])],
  ["White balance", "wb", [[0, "The camera's"], [1, "The film's"]], "For raws. Daylight film turns lamps orange, as it did."],
  ["Even out brightness", "even", [[0, "Off"], [1, "On"]], "Lifts dark photos, calms bright ones, as photo labs did."],
  ["Grain", "grain", [[true, "On"], [false, "Off"]]],
  ["Glow around lights", "glow", [[true, "On"], [false, "Off"]]],
  ["Date", "stamp", [[0, "Off"], [1, "'98 12 24", "d1"], [2, "12 24 '98", "d2"], [3, "98.12.24", "d3"]], "Burned into the corner, as a film camera's date back did."],
  ["Size", "size", bySize, "Every dot of the raw, half as wide, or small enough for a phone, as on the camera."],
  ["Files", "small", [[0, "Finest"], [1, "Smaller"]]],
];
for (const [name, key, choices, about] of SETTINGS) {
  const row = el("div", "set"), seg = el("div", "seg"); seg.setAttribute("role", "radiogroup"); seg.setAttribute("aria-label", name); if (about) row.title = about;
  for (const [v, t, cls] of choices) {
    const b = el("button", cls || "", t); b.type = "button"; b.setAttribute("role", "radio");
    b.onclick = () => { if ((key === "like" ? like : opt[key]) === v) return; opt[key] = v; if (key === "like") like = v; store("prints", JSON.stringify(opt)); marks(); changedSetting(key); };
    b.is = () => { const on = (key === "like" ? like : opt[key]) === v; b.classList.toggle("on", on); b.setAttribute("aria-checked", on); }; seg.append(b);
  }
  row.append(el("span", "", name), seg); row.id = "set-" + key; $("settings").append(row);
}
{ const p = el("p", "about"); p.id = "same"; $("set-like").after(p); }
/* Only what matters for these photos. */
function rows() {
  const c = CAMERAS[like], pictures = photos.some((p) => !p.raw), { w, h } = c.sizes[0], most = Math.max(...Object.values(CAMERAS).map((x) => x.sizes[0].w));
  $("set-like").hidden = $("same").hidden = !pictures;
  $("same").textContent = `${photos.some((p) => p.raw) ? "For JPEGs. A raw gets its own camera's print. " : ""}Same colors. At most ${w} x ${h}${w === most ? ", finer grain" : ""}.`;
  $("set-size").hidden = !photos.some((p) => CAMERAS[cameraFor(p)].sizes.length > 1);
  marks();
}
function marks() { document.querySelectorAll("#settings .seg button, #yours button").forEach((b) => b.is()); }
marks();
function changedSetting(key) {
  if (key === "like") { photos.forEach((p) => { if (p.done && !p.raw) { p.done = false; cellOf(p); } }); controls(); screen(); if (aim && !aim.raw) show(aim, true); return; }
  photos.forEach((p) => { if (p.done) { p.done = false; cellOf(p); } });
  if (key === "wb" || key === "even") { forget("look"); if (own()) photos.forEach((p) => { if (!p.bad) thumbOf(p); }); sheetSoon(); if (aim && aim.raw) { show(aim, true); return; } }
  still(); render();
}

const filmName = () => film.name.replace(/[^\w .+-]/g, "").trim() || "film";
const job = (p) => ({ camera: cameraFor(p), file: p.file, raw: p.raw, text: write(film), seed: p.seed, date: p.date, o: { wb: opt.wb, even: opt.even, grain: opt.grain, glow: opt.glow, stamp: opt.stamp, size: opt.size, quality: opt.small ? 84 : 92, ev: ev100(p) } });
const bare = (p) => p.name.replace(/\.[^.]+$/, "");
const result = (t) => { $("result").textContent = t; };

async function one(p) {
  if (working) return;
  working = { stop: true }; controls(); result("Printing...");
  try {
    if (!p.file) await plainOf(p);
    const t = performance.now(), r = await work("print", job(p), true);
    save(r.blob, `${bare(p)} ${filmName()}.jpg`); p.done = own(); cellOf(p);
    result(`Printed in ${((performance.now() - t) / 1000).toFixed(1)} s.${p.raw ? ` The camera needs about ${(CAMERAS[p.camera].sizes[opt.size] || CAMERAS[p.camera].sizes[0]).seconds}.` : ""}`);
  } catch (e) { result(`${p.name}: ${e.message}.`); }
  working = null; controls();
}

/* All that aren't left out. into: a folder, or nothing for a zip. */
async function whole(into) {
  const list = wanted(), names = new Set(), prints = [], bad = [], t = performance.now(), title = filmName(); let n = 0, bytes = 0, where = into;
  working = { stop: false }; photos.forEach((p) => { p.done = false; cellOf(p); });
  $("bar").hidden = false; const bar = (v) => { $("bar").firstElementChild.style.width = v * 100 + "%"; }; bar(0); controls(); result(`0 of ${list.length}`);
  if (into) for (let k = 1; ; k++) { const nm = k > 1 ? `${title} ${k}` : title; try { await into.getDirectoryHandle(nm); } catch { where = await into.getDirectoryHandle(nm, { create: true }); break; } }
  const free = (p) => { let k = 1, nm; do nm = bare(p) + (k > 1 ? "-" + k : "") + ".JPG"; while (k++, names.has(nm.toUpperCase())); names.add(nm.toUpperCase()); return nm; };
  await Promise.all(list.map((p, i) => { const name = free(p); return work("print", job(p)).then(async (r) => {
    if (into) { const f = await (await where.getFileHandle(name, { create: true })).createWritable(); await f.write(r.blob); await f.close(); prints.push(1); }
    else { prints[i] = { name: `${title}/${name}`, ...r }; bytes += r.size; }
    p.done = true; cellOf(p); bar(++n / list.length); if (!working.stop) result(`${n} of ${list.length}`);
  }).catch((e) => { if (e.message !== "stopped") { n++; bad.push(p); if (!into || !/^(NotAllowed|Quota)/.test(e.name)) p.bad = e.message; cellOf(p); } }); }));
  const got = prints.filter(Boolean), s = Math.max(1, Math.round((performance.now() - t) / 1000));
  if (!into && got.length) {            /* a zip holds up to 4 GB */
    let part = [], size = 0, k = 1; const more = bytes > 3.5e9, out = () => { save(zip(part), `${title}${more ? " " + k++ : ""}.zip`); part = []; size = 0; };
    for (const g of got) { if (size + g.size > 3.5e9) out(); part.push(g); size += g.size; }
    out();
  }
  result(`${working.stop ? "Stopped. " : ""}${plural(got.length, "print")} in ${s} s${got.length ? (into ? ", in the gallery, album Film prints" : ", in a zip") : ""}.${bad.length ? ` No print from ${bad.slice(0, 3).map((p) => p.name).join(", ")}${bad.length > 3 ? ` and ${bad.length - 3} more` : ""}.` : ""}`);
  working = null; $("bar").hidden = true; controls();
}
$("print-go").onclick = () => { if (working) { working.stop = true; forget("print"); result("Stopping..."); controls(); } else if (own() && photos.length > 1) whole(phone.folder()); else one(aim); };
$("print-one").onclick = () => one(aim);
$("print-folder").onclick = async () => { let d; try { d = await window.showDirectoryPicker({ mode: "readwrite" }); } catch { return; } whole(d); };

addEventListener("keydown", (e) => {
  if (trying && !/INPUT/.test(document.activeElement.tagName) && !(document.activeElement.tagName === "BUTTON" && (e.key === " " || e.key === "Enter")) && tried && tried.key(e)) { e.preventDefault(); return; }
  if (making || trying || e.ctrlKey || e.metaKey || e.altKey || /INPUT|SELECT|TEXTAREA/.test(document.activeElement.tagName) || !aim) return;
  const i = photos.indexOf(aim), to = { ArrowLeft: i - 1, ArrowRight: i + 1 }[e.key];
  if (to !== undefined) { if (photos[to]) { e.preventDefault(); show(photos[to]); photos[to].cell.focus({ preventScroll: true }); } }
  else if (e.key === "+" || e.key === "=") lighter(aim, 1); else if (e.key === "-") lighter(aim, -1);
  else if (e.key.toLowerCase() === "x" && own() && photos.length > 1) leave(aim);
});

/* ------------------------------------------------------------ the cartridge */

let label = null, turn = 0, spin = 0, out = 0, wantOut = 0.55, held = false, awake = false;
const [canvas, paintCan] = (() => {
  const c = $("can");
  const paint = () => {
    const w = c.clientWidth, h = c.clientHeight, k = Math.min(window.devicePixelRatio || 1, 2); if (!w || !label) return;
    if (c.width !== Math.round(w * k)) { c.width = Math.round(w * k); c.height = Math.round(h * k); }
    const g = c.getContext("2d"); g.setTransform(k, 0, 0, k, 0, 0); g.clearRect(0, 0, w, h);
    const s = g.createRadialGradient(w * 0.42, h - 10, 4, w * 0.42, h - 10, w * 0.42); s.addColorStop(0, "rgba(0,0,0,.7)"); s.addColorStop(1, "rgba(0,0,0,0)");
    g.save(); g.scale(1, 0.18); g.translate(0, (h - 12) / 0.18 - (h - 10)); g.fillStyle = s; g.fillRect(0, h - 200, w, 400); g.restore();
    const ch = Math.min(h - 26, w * 1.12); drawCan(g, w * 0.42 - ch * 0.25, h - ch - 14, ch, label, turn, out);
  };
  new ResizeObserver(paint).observe(c);
  return [c, paint];
})();
function roll() { if (!awake) { awake = true; requestAnimationFrame(step); } }
function step() {
  if (!held) { turn += spin; spin *= 0.94; if (Math.abs(spin) < 0.004) { const near = Math.round(turn); spin = 0; turn += (near - turn) * 0.12; if (Math.abs(near - turn) < 0.0008) turn = near; } }
  out += (wantOut - out) * 0.12;
  paintCan();
  if (held || spin || turn !== Math.round(turn) || Math.abs(wantOut - out) > 0.002) requestAnimationFrame(step); else awake = false;
}
{ let x0, t0; drag(canvas, (x, y, first) => { if (first) { held = true; x0 = x; t0 = turn; spin = 0; } else { const t = t0 + (x - x0) / 260; spin = (t - turn) * 0.7; turn = t; } roll(); }, () => { held = false; roll(); }); }
function newLabel(jump) { label = labelOf(cam, film); document.documentElement.style.setProperty("--a", hex(readable(film.accent))); if (jump && !calm) { spin = 0.115; out = 0; } else if (jump) out = wantOut; roll(); paintCan(); }
/* on black, a dark color needs some help */
function readable(c) { const l = (299 * c[0] + 587 * c[1] + 114 * c[2]) / 1000, t = l < 95 ? (95 - l) / (255 - l) : 0; return c.map((v) => v + (255 - v) * t); }

/* ------------------------------------------------------------- the shelf */

function makeShelf() {
  const box = $("shelf");
  shelf.forEach((s, i) => {
    s.label = labelOf(cam, s.film, 512);
    const b = el("button", "roll"), c = el("canvas"), n = el("span", "", s.film.name); b.type = "button"; b.setAttribute("role", "option"); b.append(c, n); b.title = `${s.film.maker} ${s.film.name}: ${s.film.desc}`;
    const k = Math.min(window.devicePixelRatio || 1, 2), w = 74, h = 108; c.width = w * k; c.height = h * k;
    let t = 0, sp = 0, on = false;
    s.paint = () => { const g = c.getContext("2d"); g.setTransform(k, 0, 0, k, 0, 0); g.clearRect(0, 0, w, h); drawCan(g, 8, 2, h - 6, s.label, t); };
    const go = () => { t += sp; if (sp > 0 && t >= 1) { t = 0; sp = 0; on = false; } s.paint(); if (on) requestAnimationFrame(go); };
    b.onpointerenter = (e) => { if (!calm && e.pointerType === "mouse" && !on) { on = true; sp = 0.028; go(); } };
    b.onclick = () => take(i);
    s.paint(); s.button = b; box.append(b);
  });
  for (const [id, d] of [["left", -1], ["right", 1]]) $(id).onclick = () => box.scrollBy({ left: d * box.clientWidth * 0.7, behavior: "smooth" });
}

function onShelf(i) { shelf.forEach((s, k) => { s.button.classList.toggle("on", k === i); s.button.setAttribute("aria-selected", k === i); }); }
/* Another film: the prints that are done were on the last one. */
function fresh() { if (!working) photos.forEach((p) => { if (p.done) { p.done = false; cellOf(p); } }); }
function take(i) {
  keep(); film = read(shelf[i].text); film.wb = film.wb || "AS_SHOT"; onShelf(i);
  shelf[i].button.scrollIntoView({ inline: "center", block: "nearest", behavior: calm ? "auto" : "smooth" });
  fresh(); swap();
  if (opt.wb && own() && !making) changedSetting("wb");
}

/* ------------------------------------------------------ changing, undoing */

let last = 0;
function keep() { past.push(JSON.stringify(film)); if (past.length > 120) past.shift(); future.length = 0; buttons(); }
/* A drag is one step back, not a hundred. */
function change(fn) { const t = performance.now(); if (t - last > 700) keep(); last = t; fn(film); soon(); remember(); sheetSoon(300); }
function back(a, b) { if (!a.length) return; b.push(JSON.stringify(film)); film = JSON.parse(a.pop()); last = 0; still(); changedAll(false); buttons(); }
function buttons() { $("undo").disabled = !past.length; $("redo").disabled = !future.length; }
$("undo").onclick = () => back(past, future); $("redo").onclick = () => back(future, past);
addEventListener("keydown", (e) => { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "z" && !/INPUT/.test(document.activeElement.tagName)) { e.preventDefault(); e.shiftKey ? back(future, past) : back(past, future); } });
let rem; function remember() { clearTimeout(rem); rem = setTimeout(() => { try { localStorage.setItem("film", write(film)); } catch { } if (making && screens.has(like)) screens.get(like).then((s) => s && s.film(write(film))); }, 350); }

function changedAll(jump) { fields(); pages(); newLabel(jump); render(); paintAll(); remember(); sheetSoon(); }
const widgets = [];
function paintAll() { widgets.forEach((w) => w.draw()); }

/* --------------------------------------------------------------- the bench */

const text = { name: (v) => { film.name = v; film.words = ""; }, maker: (v) => (film.maker = v), desc: (v) => (film.desc = v), iso: (v) => (film.iso = clamp(parseInt(v) || 0, 0, 12800)) };
for (const id in text) $(id).addEventListener("input", (e) => { change(() => text[id](e.target.value)); newLabel(false); });
for (const id of ["accent", "accent2"]) $(id).addEventListener("input", (e) => { change(() => (film[id] = unhex(e.target.value))); newLabel(false); designs(); });
for (const k in KINDS) { const b = el("button", "chip", KINDS[k]); b.type = "button"; b.dataset.k = k; b.onclick = () => { change(() => { film.kind = k; if (k === "BW") film.bw = film.bw || [30, 59, 11]; else film.bw = null; }); newLabel(false); fields(); pages(); }; $("kinds").append(b); }
/* Eight designs for films of your own, and the one the film came with. */
let came = 0;
for (let i = 0; i < 9; i++) { const b = el("button", "design"); b.type = "button"; b.append(el("canvas")); b.setAttribute("role", "radio"); b.setAttribute("aria-label", i < 8 ? "Design " + (i + 1) : "The one it came with"); b.onclick = () => { change(() => (film.label = i < 8 ? i : came)); newLabel(false); spin = 0.03; roll(); designs(); }; $("labels").append(b); }
function designs() {
  if (film.label > 7) came = film.label;
  [...$("labels").children].forEach((b, i) => {
    const n = i < 8 ? i : came; b.hidden = i === 8 && came < 8; if (b.hidden) return;
    const c = b.firstChild, l = labelOf(cam, { ...film, label: n }, 256); c.width = 60; c.height = 62;
    c.getContext("2d").drawImage(l, l.width * 0.3, 0, l.width * 0.4, l.height, 0, 0, 60, 62); b.classList.toggle("on", film.label === n); b.setAttribute("aria-checked", film.label === n);
  });
}
function fields() {
  $("name").value = film.name; $("maker").value = film.maker; $("desc").value = film.desc; $("iso").value = film.iso || "";
  $("film-name").textContent = film.name; $("film-maker").textContent = [film.maker, film.iso ? "ISO " + film.iso : "", KINDS[film.kind]].filter(Boolean).join("  \u00b7  "); $("film-desc").textContent = film.desc;
  $("accent").value = hex(film.accent); $("accent2").value = hex(film.accent2);
  [...$("kinds").children].forEach((b) => b.classList.toggle("on", b.dataset.k === film.kind)); if (making) designs();
}

/* --------------------------------------------------------------- the panel */

const K = (label, key, min, max, home, more = {}) => knob({ label, min, max, home, get: () => film[key], set: (v) => change(() => (film[key] = v)), ...more });
const A = (label, key, i, min, max, home, more = {}) => knob({ label, min, max, home, get: () => film[key][i], set: (v) => change(() => (film[key][i] = v)), ...more });
const plus = (v) => (v > 0 ? "+" : "") + v;
let page = 0;
const group = (title, about, ...kids) => { const s = el("section", "group"); s.append(el("h3", "", title)); if (about) s.append(el("p", "about", about)); s.append(...kids); return s; };
const row = (...w) => { const r = el("div", "knobs"); for (const x of w) { r.append(x.el); widgets.push(x); } return r; };

function tones() {
  const c = curves({ get: (k) => film[k], set: (k, p) => change(() => (film[k] = p)), histogram: () => histogram }); c.live = true; widgets.push(c);
  return [group("Curve", "Tap to add a point, drag it, throw it out to remove it.", c.el),
    group("Print", "", row(
      K("Exposure", "exposure", -2, 2, 0, { step: 0.05, show: (v) => plus(Math.round(v * 100) / 100) + " EV" }),
      K("Contrast", "contrast", 50, 160, 100), K("Sharpness", "sharp", 0, 100, 35)))];
}

function colors() {
  if (film.kind === "BW") {
    const look = [["No filter", [30, 59, 11]], ["Yellow", [40, 54, 6]], ["Orange", [58, 40, 2]], ["Red", [88, 14, -2]], ["Green", [16, 76, 8]], ["Blue", [6, 24, 70]]];
    const chips = el("div", "chips"); for (const [n, v] of look) { const b = el("button", "chip", n); b.type = "button"; b.onclick = () => { change(() => (film.bw = v.slice())); paintAll(); }; chips.append(b); }
    return [group("Filter on the lens", "Red makes skies dark and skin pale. Green does the opposite.", chips),
      group("What each color adds to the gray", "", row(A("Red", "bw", 0, -50, 150, 30), A("Green", "bw", 1, -50, 150, 59), A("Blue", "bw", 2, -50, 150, 11))),
      group("Tone", "Warm like an old print, or cold.", tints())];
  }
  const name = el("b", "", HUES[0]); let at = 0;
  const lum = knob({ label: "Brightness", min: 60, max: 140, home: 100, small: true, get: () => film.hueLum[at], set: (v) => change(() => (film.hueLum[at] = v)), show: (v) => v + " %" });
  const w = wheel({ get: (i) => ({ sat: film.hueSat[i], rot: film.hueRot[i], lum: film.hueLum[i] }), set: (i, v) => change(() => { film.hueSat[i] = v.sat; film.hueRot[i] = v.rot; }), chosen: (i) => { at = i; name.textContent = HUES[i]; lum.draw(); } });
  w.live = true; widgets.push(w, lum);
  const side = el("div", "side"); side.append(name, lum.el); const box = el("div", "wheelbox"); box.append(w.el, side);
  const layer = (r) => { const others = [0, 1, 2].filter((x) => x !== r), n = ["red", "green", "blue"];
    return others.map((c) => knob({ label: `${n[c]} into ${n[r]}`, min: -40, max: 40, home: 0, small: true, get: () => film.mix[r * 3 + c], set: (v) => change(() => { film.mix[r * 3 + c] = v; film.mix[r * 3 + r] = 100 - film.mix[r * 3 + others[0]] - film.mix[r * 3 + others[1]]; }) })); };
  const more = el("details", "more"), sum = el("summary", "", "The film's layers"); more.append(sum, el("p", "about", "Each layer of a real film also sees a little of the other colors. This is where films differ most."), row(...layer(0), ...layer(1), ...layer(2)));
  return [group("Six colors", "Pull a dot out for more of that color, around for another hue.", box),
    group("All of them", "", row(K("Color", "sat", 0, 200, 100), A("Pale shadows", "fade", 0, -50, 100, 41, { title: "How much color the darkest parts lose" }), A("Pale lights", "fade", 1, -50, 100, 55, { title: "How much color the brightest parts lose" }))),
    group("Tints", "", tints()), more];
}
function tints() { const r = el("div", "tints"); for (const [l, k] of [["Shadows", "splitSh"], ["Highlights", "splitHi"]]) { const t = tint({ label: l, get: () => film[k], set: (v) => change(() => (film[k] = v)) }); widgets.push(t); r.append(t.el); } return r; }

/* A little picture of the page's own, on the film. draw: paints the plain
 * print, one dot of it for one dot here. */
const bench = document.createElement("canvas"), benchPen = bench.getContext("2d", { willReadFrequently: true });
function strip(w, h, draw, only) {
  if (bench.width !== w || bench.height !== h) { bench.width = w; bench.height = h; }
  draw(benchPen, w, h);
  eng.memory().set(benchPen.getImageData(0, 0, w, h).data, eng.scratchAt);
  if (only) eng.core.lab_grain(eng.scratchAt, w, h, 0, 0, 1, 7); else eng.expose(eng.scratchAt, w, h, {}, { big: 1, light: true, which: 1, all: [w, h], seed: 7 });
  const im = eng.pixels(eng.scratchAt, w, h);
  benchPen.putImageData(im, 0, 0); return bench;
}

function grains() {
  const p = pad({ label: "Grain", x: { label: "Coarser", min: 0, max: 100, get: () => film.grainSize, set: (v) => change(() => (film.grainSize = v)) }, y: { label: "Stronger", min: 0, max: 100, get: () => film.grain, set: (v) => change(() => (film.grain = v)) },
    back: (g, w, h) => {                /* the real thing, on gray, three times as large */
      const n = Math.ceil(w / 3), m = Math.ceil(h / 3);
      const im = strip(n, m, (q) => { const l = q.createLinearGradient(0, 0, n, 0); l.addColorStop(0, "#303030"); l.addColorStop(1, "#c4c4c4"); q.fillStyle = l; q.fillRect(0, 0, n, m); }, true);
      g.imageSmoothingEnabled = false; g.drawImage(im, 0, 0, n * 3, m * 3);
    } }); p.live = true; widgets.push(p);
  return [group("Grain", "Right is coarser, up is stronger. Hold the photo to see it life-size.", p.el)];
}

/* Lamps at night: where, and how large. */
const LAMPS = [[0.2, 0.34, 7], [0.47, 0.22, 4], [0.7, 0.5, 10], [0.36, 0.72, 3], [0.9, 0.26, 3], [0.55, 0.82, 2.5], [0.08, 0.8, 2.5]];
function glows() {
  const p = pad({ label: "Glow", cls: "night", x: { label: "Wider", min: 4, max: 40, get: () => film.halation[2], set: (v) => change(() => (film.halation[2] = v)) }, y: { label: "Brighter", min: 0, max: 300, get: () => film.halation[0], set: (v) => change(() => (film.halation[0] = v)) },
    back: (g, w, h) => {                /* what the film makes of them, life-size */
      w = Math.round(w); h = Math.round(h);
      g.drawImage(strip(w, h, (q) => {
        q.fillStyle = "#0b0c10"; q.fillRect(0, 0, w, h);
        for (const [x, y, r] of LAMPS) { const l = q.createRadialGradient(x * w, y * h, r * 0.7, x * w, y * h, r * 1.3); l.addColorStop(0, "#fff"); l.addColorStop(1, "rgba(255,240,214,0)"); q.fillStyle = l; q.beginPath(); q.arc(x * w, y * h, r * 1.3, 0, 7); q.fill(); }
      }), 0, 0, w, h);
    } }); p.live = true; widgets.push(p);
  const c = el("input"); c.type = "color"; c.value = hex(film.halTint); c.setAttribute("aria-label", "The glow's color"); c.oninput = () => change(() => (film.halTint = unhex(c.value)));
  const s = el("label", "swatch wide"); s.append(c, el("span", "", "Its color"));
  return [group("Glow around lights", "Light that bounces back from the film's base, in a ring. Red on cinema film, hardly there on others.", p.el, s),
    group("", "", row(A("Starts at", "halation", 1, 150, 252, 232, { title: "How bright a spot has to be" })))];
}

const parts = [["Tones", tones], ["Color", colors], ["Grain", grains], ["Glow", glows]];
parts.forEach(([n], i) => { const b = el("button", "", n); b.type = "button"; b.setAttribute("role", "tab"); b.onclick = () => { page = i; pages(); }; $("tabs").append(b); });
function pages() { widgets.length = 0; [...$("tabs").children].forEach((b, i) => { b.classList.toggle("on", i === page); b.setAttribute("aria-selected", i === page); }); $("pages").replaceChildren(...parts[page][1]()); }

/* ------------------------------------------------------------ the cameras
 * Each brings a screen along, screen.js in its folder, which fills a box. Below the photo while
 * a film is made, and on a page of its own to try one. */

const TRY = Object.keys(CAMERAS).find((id) => CAMERAS[id].try), screens = new Map(); let tried = null, box = null;
const more = {
  films: shelfFiles,
  say: toast,
  save(prints) { if (!prints.length) { toast("There are no prints on its card yet."); return; } if (prints.length === 1) save(prints[0].blob, prints[0].name.split("/").pop()); else prints.reduce((p, f) => p.then(async (l) => [...l, { ...f, size: f.blob.size, crc: crcOf(new Uint8Array(await f.blob.arrayBuffer())) }]), Promise.resolve([])).then((l) => save(zip(l), "Filmback prints.zip")); },
};
function screenOf(id) {
  if (!screens.has(id)) screens.set(id, (async () => {
    const at = new URL(CAMERAS[id].at, location.href).href, look = el("link"), b = el("div", "cam"); look.rel = "stylesheet"; look.href = at + "screen.css";
    const styled = new Promise((y) => { look.onload = look.onerror = y; }); document.head.append(look);
    const { camera } = await import(at + "screen.js"); await styled;
    return Object.assign(camera(b, more), { box: b });
  })().catch(() => { screens.delete(id); toast(`The ${nameOf(id)}'s screen can't be loaded just now.`); return null; }));
  return screens.get(id);
}
/* The one that belongs on the page as it is now. */
let asked = 0;
async function screen() {
  const my = ++asked, id = trying ? TRY : like;
  if (box && !(making || trying)) { box.off(); return; }
  if (!(making || trying)) return;
  const s = await screenOf(id); if (my !== asked || !s) return;
  if (box && box !== s) { box.off(); box.box.remove(); }
  box = s; if (trying) tried = s; $(making ? "slot" : "stage").append(s.box); s.film(write(film)); s.on(making);
}
for (const id in CAMERAS) { const b = el("button", "", nameOf(id)); b.type = "button"; b.setAttribute("role", "radio"); b.onclick = () => { if (like === id) return; like = opt.like = id; store("prints", JSON.stringify(opt)); changedSetting("like"); }; b.is = () => { b.classList.toggle("on", like === id); b.setAttribute("aria-checked", like === id); }; $("yours").append(b); }

/* ---------------------------------------------------------- in and out */

function mode(m) {
  making = m === "make"; trying = m === "try";
  for (const n of ["develop", "make", "try"]) { const on = n === m; document.body.classList.toggle(n, on); $("mode-" + n).classList.toggle("on", on); $("mode-" + n).setAttribute("aria-selected", on); }
  screen(); fields(); still(); render(); paintAll(); paintCan();
}
$("mode-make").onclick = $("change").onclick = () => mode("make"); $("mode-develop").onclick = () => mode("develop"); $("mode-try").hidden = !TRY; if (TRY) $("mode-try").firstElementChild.append(" " + nameOf(TRY)); $("mode-try").onclick = () => { mode("try"); document.activeElement.blur(); };

async function takeFiles(files) {
  const f = [...files].find((x) => isFilm(x.name));
  if (f && (files.length === 1 || !(await sift(files)).photos.length)) {
    const r = read(await f.text()); if (!r.name) { toast("That doesn't look like a film."); return; }
    keep(); film = r; onShelf(-1); fresh(); swap(); toast(r.name + " is loaded"); return;
  }
  add([...files]);
}
for (const id of ["pick", "pickfolder", "pickfilm"]) $(id).onchange = async (e) => { const f = [...e.target.files]; e.target.value = ""; if (f.length) takeFiles(f); };
$("open").onclick = () => $("pickfilm").click();
let depth = 0;
addEventListener("dragenter", (e) => { e.preventDefault(); depth++; document.body.classList.add("dropping"); });
addEventListener("dragleave", () => { if (--depth <= 0) { depth = 0; document.body.classList.remove("dropping"); } });
addEventListener("dragover", (e) => e.preventDefault());
addEventListener("drop", async (e) => { e.preventDefault(); depth = 0; document.body.classList.remove("dropping"); const plain = [...e.dataTransfer.files], f = await gather(e.dataTransfer.items); if (f.length || plain.length) takeFiles(f.length ? f : plain); });

$("save").onclick = () => { const can = el("canvas"), pen = can.getContext("2d"); can.width = 176; can.height = 252; pen.scale(2, 2); drawCan(pen, 6, 2, 120, labelOf(cam, film, 1024), 0); phone.film(write(film), fileName(film), needs().trim(), can.toDataURL("image/webp", 0.86)); spin = 0.12; out = 0; roll(); };
/* Older Filmbacks pass over a word that they don't know, and the film looks different there. */
function needs() {
  const words = new Set(write(film).split("\n").map((l) => l.split(/\s/)[0]));
  return Object.values(CAMERAS).map((c) => { const v = Object.keys(c.needs).filter((w) => words.has(w)).map((w) => c.needs[w]).sort().pop(); return v ? ` The ${c.name} needs Filmback ${v.replace(/\.0$/, "")} or later for it.` : ""; }).join("");
}
$("share").onclick = async () => { phone.share("https://au12.github.io/Filmback/#f=" + toLink(film), film.name); };

$("dice").onclick = () => {
  keep();
  const any = (a) => a[Math.floor(Math.random() * a.length)], r = (a, b) => a + Math.random() * (b - a), i = (a, b) => Math.round(r(a, b));
  const base0 = any(shelf.filter((s) => s.file !== "PLAIN.FLM")), f = read(base0.text), h = r(0, 360), rgb = (h1, s, l) => { const q = (n) => { const k = (n + h1 / 30) % 12; return Math.round(255 * (l - s * Math.min(l, 1 - l) * Math.max(-1, Math.min(k - 3, 9 - k, 1)))); }; return [q(0), q(8), q(4)]; };
  const first = ["Velvet", "Harbor", "Copper", "Winter", "Marigold", "Static", "Juniper", "Neon", "Paper", "Desert", "Cobalt", "Ember", "Orchid", "Granite", "Honey", "Saffron", "Drizzle", "Lantern"], iso = any([50, 64, 100, 125, 160, 200, 250, 400, 500, 800, 1600]);
  f.name = `${any(first)} ${iso}`; f.maker = "Filmback"; f.iso = iso; f.desc = `A cousin of ${base0.film.name}`; f.accent = rgb(h, r(0.5, 0.9), r(0.35, 0.62)); f.accent2 = Math.random() < 0.4 ? [240, 236, 226] : rgb((h + any([150, 180, 210, 40])) % 360, 0.7, r(0.35, 0.75)); f.label = i(0, 7); f.words = "";
  f.contrast = i(88, 116); f.sat = clamp(f.sat + i(-18, 22), 30, 170); f.hueRot = f.hueRot.map((v) => clamp(v + i(-9, 9), -60, 60)); f.hueSat = f.hueSat.map((v) => clamp(v + i(-18, 18), 20, 190));
  const a = r(0, 6.28), s = r(0, 7), t = (x, k) => { const c = Math.cos(x) * k, d = Math.sin(x) * k; return [c, -c / 2 + 0.866 * d, -c / 2 - 0.866 * d].map(Math.round); }; f.splitSh = t(a, s); f.splitHi = t(a + 3.14 + r(-0.6, 0.6), s * 0.8);
  f.grain = clamp(Math.round(4 + Math.sqrt(iso) * r(0.5, 1.1)), 0, 90); f.grainSize = clamp(i(10, 24) + iso / 40, 8, 70); if (Math.random() < 0.3) { f.halation = [i(60, 190), i(200, 236), i(20, 32)]; f.halTint = any([[255, 60, 24], [255, 120, 40], [120, 160, 255], [255, 80, 140]]); }
  film = f; onShelf(-1); fresh(); swap();
};

/* ---------------------------------------------------------------- begin */

await boot();
await document.fonts.load('600 20px "Barlow Semi Condensed"');
makeShelf(); buttons();
let start = 0; const m = location.hash.match(/f=([\w-]+)/), had = stored("film");
const given = phone.first(); try { if (given) film = read(given); else if (m) film = fromLink(m[1]); else if (had) film = read(had); else start = 1; } catch { start = 1; }
if (start) film = read(shelf[0].text);
onShelf(shelf.findIndex((s) => write(s.film) === write(film)));
fields(); pages(); newLabel(true); mode(location.hash === "#camera" && TRY ? "try" : location.hash.startsWith("#make") || given ? "make" : "develop");
$("versions").textContent = Object.values(CAMERAS).map((c) => `${c.name} ${c.release || "next after " + c.version}`).join(", ");
layOut(); samples.forEach(thumbOf);
await show(samples[0]);
document.body.classList.add("ready");
const at = shelf.find((s) => s.button.classList.contains("on")); if (at) at.button.scrollIntoView({ inline: "center", block: "nearest" });
