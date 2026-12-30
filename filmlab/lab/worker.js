/* worker.js - develops beside the page, so that the page stays quick. Several
 * of these share a roll. Each holds one camera's engine; roll.js sees to that.
 *
 * GPL-2.0-or-later. Part of Filmback. */
import { engine, SMALLEST } from "./engine.js?1251319482";
import { dateOf, notesFor } from "./exif.js?1251319482";
import { crcOf as crc } from "./crc.js?1251319482";

let ready = null;
const bytes = async (f, n) => new Uint8Array(await (n ? f.slice(0, n) : f).arrayBuffer());
const NOTES = 131072;                   /* the start of a file, with its notes */

/* A plain print of a raw: the page puts films on it. */
async function plain(e, { file, text, o }) {
  const jpeg = e.develop(await bytes(file), text, { ...o, grain: false, glow: false, stamp: 0, quality: 95 }, 1);
  return { blob: new Blob([jpeg], { type: "image/jpeg" }), date: e.date(), turned: e.turned() };
}

/* A small plain one, for the contact sheet. */
async function look(e, { file, raw, text, o }) {
  if (raw) { const im = e.look(await bytes(file), text, o); return { im, date: e.date(), turned: e.turned() }; }
  const date = dateOf(await bytes(file, NOTES)), all = await createImageBitmap(file), k = 240 / Math.max(all.width, all.height), w = Math.max(1, Math.round(all.width * k)), h = Math.max(1, Math.round(all.height * k));
  const g = new OffscreenCanvas(w, h).getContext("2d"); g.imageSmoothingQuality = "high"; g.drawImage(all, 0, 0, w, h); all.close();
  return { im: g.getImageData(0, 0, w, h), date, turned: 0 };
}

/* The print. A raw goes its camera's way, dot for dot. A finished picture gets
 * the film on top, a tile at a time, no larger than the camera's own prints. */
async function print(e, { file, raw, text, o, seed, date }) {
  if (raw) return done(e.develop(await bytes(file), text, o, seed));
  const all = await createImageBitmap(file), side = Math.max(all.width, all.height), size = e.sizeOf(o);
  const k = Math.min(e.bigness(all.width, all.height), Math.max(1, SMALLEST / side), size ? e.wide(size) / side : 9), w = Math.round(all.width * k), h = Math.round(all.height * k), big = Math.max(1, e.bigness(w, h));
  const c = new OffscreenCanvas(w, h), g = c.getContext("2d", { willReadFrequently: true }), T = 1024; g.imageSmoothingQuality = "high"; g.drawImage(all, 0, 0, w, h);
  e.core.lab_clear(); e.film(text);
  const v = { big, all: [w * big, h * big], date, seed, ev: o.ev || 0 };
  /* a small one tells how bright it is, and where the light glows */
  const q = Math.min(1, SMALLEST / Math.max(w, h)), sw = Math.round(w * q), sh = Math.round(h * q), s = new OffscreenCanvas(sw, sh).getContext("2d", { willReadFrequently: true });
  s.imageSmoothingQuality = "high"; s.drawImage(all, 0, 0, sw, sh); all.close();
  const at = e.core.lab_room(Math.max(sw * sh, T * T) * 4);
  e.memory().set(s.getImageData(0, 0, sw, sh).data, at);
  if (o.even) v.ev += e.core.lab_meter(at, sw, sh);
  if (v.ev) e.core.lab_lighter(at, sw * sh, Math.round(v.ev));
  if (o.glow !== false) e.core.lab_light(at, sw, sh, big * w / sw, 0);
  for (let y = 0; y < h; y += T) for (let x = 0; x < w; x += T) {
    const tw = Math.min(T, w - x), th = Math.min(T, h - y);
    e.memory().set(g.getImageData(x, y, tw, th).data, at);
    e.expose(at, tw, th, o, { ...v, x0: x * big, y0: y * big });
    g.putImageData(e.pixels(at, tw, th), x, y);
  }
  e.core.lab_clear();
  let jpeg = await bytes(await c.convertToBlob({ type: "image/jpeg", quality: (o.quality || 92) / 100 }));
  const notes = notesFor(await bytes(file, NOTES), w, h);
  if (notes) { const both = new Uint8Array(jpeg.length + notes.length); both.set(jpeg.subarray(0, 2)); both.set(notes, 2); both.set(jpeg.subarray(2), 2 + notes.length); jpeg = both; }
  return done(jpeg);
}
const done = (b) => ({ blob: new Blob([b], { type: "image/jpeg" }), crc: crc(b), size: b.length });

const jobs = { plain, look, print };
onmessage = async ({ data }) => {
  try { postMessage({ id: data.id, out: await jobs[data.what](await (ready ||= engine(data.camera)), data) }); }
  catch (err) { postMessage({ id: data.id, error: (err && err.message) || "it can't be read" }); }
};
