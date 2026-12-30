/* roll.js - many photos at once: finding them, sharing them out to the
 * workers, and one file to take the prints home in.
 *
 * GPL-2.0-or-later. Part of Filmback. */

import { modelOf } from "./exif.js?1251319482";
import { CAMERAS, cameraOf } from "./cameras.js?1251319482";
export { crcOf } from "./crc.js?1251319482";

/* ---- the workers
 *
 * Each holds one camera's engine, with the memory that a raw needs, and that is a lot. When
 * photos of another camera come, a new worker takes the old one's place. */

const most = Math.max(1, Math.min(matchMedia("(pointer: coarse)").matches ? 2 : 4, (navigator.hardwareConcurrency || 4) - 1));
const idle = [], waiting = [], asked = new Map();
let made = 0, count = 0;

function hire(camera) {
  const w = new Worker("worker.js?1251319482", { type: "module" }); made++; w.camera = camera;
  w.onmessage = ({ data }) => { const j = asked.get(data.id); asked.delete(data.id); idle.push(w); next(); data.error ? j.no(new Error(data.error)) : j.yes(data.out); };
  w.onerror = (e) => { for (const [id, j] of asked) if (j.w === w) { asked.delete(id); j.no(new Error(e.message || "it can't be read")); } w.terminate(); made--; next(); };
  return w;
}
function next() {
  while (waiting.length) {
    const camera = waiting[0].data.camera, i = idle.findIndex((w) => w.camera === camera); let w;
    if (i >= 0) w = idle.splice(i, 1)[0];
    else if (made < most) w = hire(camera);
    else if (idle.length) { idle.shift().terminate(); made--; w = hire(camera); }
    else return;
    const j = waiting.shift(), id = ++count;
    j.w = w; asked.set(id, j); w.postMessage({ ...j.data, camera: CAMERAS[w.camera], what: j.what, id });
  }
}
/* what: plain, look or print. data.camera: whose engine. first: before the others that wait. */
export const work = (what, data, first) => new Promise((yes, no) => { waiting[first ? "unshift" : "push"]({ what, data, yes, no }); next(); });
/* Nobody needs these any more. */
export function forget(what) { for (let i = waiting.length; i--;) if (waiting[i].what === what) waiting.splice(i, 1)[0].no(new Error("stopped")); }

/* ---- finding photos */

const RAW = /\.(cr2|cr3|crw|dng|nef|nrw|arw|sr2|raf|orf|rw2|pef|srw|x3f|3fr|fff|iiq|rwl|erf|mrw|gpr)$/i, PICTURE = /\.(jpe?g|png|webp|avif|gif|bmp|heic|heif|tiff?)$/i, FILM = /\.(flm|fs)$/i, CANON = /\.cr[23]$/i;
export const isFilm = (n) => FILM.test(n);

/* What was dropped, with everything inside of folders. */
export async function gather(items) {
  const out = [], entries = [...items].map((i) => i.webkitGetAsEntry && i.webkitGetAsEntry()).filter(Boolean);
  const walk = async (e) => {
    if (e.isFile) { const f = await new Promise((y) => e.file(y, () => y(null))); if (f) { f.at = e.fullPath; out.push(f); } return; }
    const r = e.createReader();
    for (;;) { const some = await new Promise((y) => r.readEntries(y, () => y([]))); if (!some.length) break; for (const s of some) await walk(s); }
  };
  for (const e of entries) await walk(e);
  return out;
}

/* Which of these are photos, in the order they were taken, and which camera each raw is from.
 * A raw that has a finished picture beside it counts once: the raw, if its camera has a
 * Filmback, otherwise the picture. Prints of the camera stay out.
 * Gives { photos: [{ file, name, raw, camera, seed }], instead: how many pictures stand in for
 * their raw, left: the raws that nothing can be done with, { name, model } }. */
export async function sift(files) {
  const path = (f) => f.at || f.webkitRelativePath || f.name, stem = (f) => path(f).replace(/\.[^.]+$/, "").toUpperCase(), many = files.length > 1;
  const good = [...files].filter((f) => (RAW.test(f.name) || PICTURE.test(f.name) || /^image\//.test(f.type)) && f.name[0] !== "." && !(many && /(^|\/)ROLL\d{4}\//i.test(path(f))));
  const raws = good.filter((f) => RAW.test(f.name)), pictures = good.filter((f) => !RAW.test(f.name)), known = new Map(), left = [];
  await Promise.all(raws.map(async (f) => {
    let model = ""; try { model = modelOf(new Uint8Array(await f.slice(0, 65536).arrayBuffer())); } catch { /* it can't be opened */ }
    const camera = cameraOf(model); if (camera) known.set(stem(f), [f, camera]); else left.push({ name: f.name, model, stem: stem(f) });
  }));
  const beside = new Set(pictures.map(stem)), of = (f) => { const k = known.get(stem(f)); return k && k[0] === f ? k[1] : null; };
  return {
    photos: good.filter((f) => (RAW.test(f.name) ? of(f) : !known.has(stem(f)))).sort((a, b) => path(a).localeCompare(path(b), "en", { numeric: true }))
      .map((f) => ({ file: f, name: f.name, raw: RAW.test(f.name), camera: RAW.test(f.name) ? of(f) : null, seed: seedOf(f.name, path(f), RAW.test(f.name)) })),
    instead: left.filter((r) => beside.has(r.stem)).length,
    left: left.filter((r) => !beside.has(r.stem)).sort((a, b) => a.name.localeCompare(b.name, "en", { numeric: true })).map(({ name, model }) => ({ name, model })),
  };
}

/* Why some raws have no print, in a line or two for the page. */
export function about({ instead, left }) {
  const say = [], [r] = left, plain = (m) => m.replace(/^Canon (?=EOS)/, "");
  if (instead) say.push(`${instead === 1 ? "One raw is" : `${instead} raws are`} from a camera that has no Filmback. The JPEG${instead === 1 ? " beside it takes its" : "s beside them take their"} place.`);
  if (left.length === 1) say.push(r.model ? `${r.name} is from ${/^[aeiou]/i.test(plain(r.model)) ? "an" : "a"} ${plain(r.model)}, which has no Filmback. A JPEG of it works.` : CANON.test(r.name) ? `${r.name} can't be read.` : `${r.name} is from a camera that has no Filmback. A JPEG of it works.`);
  if (left.length > 1) { const from = [...new Set(left.map((x) => plain(x.model)).filter(Boolean))]; say.push(`${left.length} raws are left out${from.length ? `, from ${from.slice(0, 3).join(", ")}${from.length > 3 ? " and others" : ""}, which ${from.length > 1 ? "have" : "has"} no Filmback. JPEGs of them work.` : left.every((x) => CANON.test(x.name)) ? ": they can't be read." : ": their cameras have no Filmback. JPEGs of them work."}`); }
  return say.join(" ");
}

/* Its own grain, and for a raw the same that its camera gives it: by the folder and the number
 * on the card. The engine makes one number of that. */
function seedOf(name, path, raw) {
  const m = raw && name.match(/^([A-Z0-9_]{4})(\d{4})\.CR[23]$/i), d = path.match(/(?:^|\/)(\d{3})[A-Z0-9_]{5}\//i);
  if (m) return { folder: d ? +d[1] : 100, number: +m[2], adobe: m[1][0] === "_" ? 1 : 0 };
  let h = 7; for (const c of name) h = (h * 31 + c.charCodeAt(0)) >>> 0;
  return h % 9990000 + 1;
}

/* ---- one file with all of them in it. files: { name, blob, crc, size }. The
 * prints are packed already, so they only go one after the other. */
export function zip(files) {
  const enc = new TextEncoder(), parts = [], list = [], d = new Date();
  const day = ((d.getFullYear() - 1980) << 9) | ((d.getMonth() + 1) << 5) | d.getDate(), time = (d.getHours() << 11) | (d.getMinutes() << 5) | (d.getSeconds() >> 1);
  let at = 0;
  const head = (sign, f, n, central) => {
    const b = new DataView(new ArrayBuffer(central ? 46 : 30)); let p = 0; const w = (v, k) => { k === 2 ? b.setUint16(p, v, true) : b.setUint32(p, v, true); p += k; };
    w(sign, 4); if (central) w(20, 2); w(20, 2); w(0x800, 2); w(0, 2); w(time, 2); w(day, 2); w(f.crc, 4); w(f.size, 4); w(f.size, 4); w(n.length, 2); w(0, 2);
    if (central) { w(0, 2); w(0, 2); w(0, 2); w(0, 4); w(f.at, 4); }
    return new Uint8Array(b.buffer);
  };
  for (const f of files) { const n = enc.encode(f.name); f.at = at; parts.push(head(0x04034B50, f, n), n, f.blob); at += 30 + n.length + f.size; }
  const start = at;
  for (const f of files) { const n = enc.encode(f.name); list.push(head(0x02014B50, f, n, true), n); at += 46 + n.length; }
  const e = new DataView(new ArrayBuffer(22)); e.setUint32(0, 0x06054B50, true); e.setUint16(8, files.length, true); e.setUint16(10, files.length, true); e.setUint32(12, at - start, true); e.setUint32(16, start, true);
  return new Blob([...parts, ...list, new Uint8Array(e.buffer)], { type: "application/zip" });
}
