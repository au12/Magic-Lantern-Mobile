/* engine.js - the cameras' engines, for the page and for its workers.
 *
 * Everything that happens to a picture happens in a camera's engine.wasm: its own code, built
 * for the browser from its own repository. This file moves pictures in and out of its memory.
 * What an engine has to answer is in docs/film-lab.md. The cameras' screens are their own, too.
 *
 * GPL-2.0-or-later. Part of Filmback. */

const enc = new TextEncoder(), dec = new TextDecoder();

export const API = 1;
export const SMALLEST = 1400;           /* a finished picture is made at least this wide */

/* camera: one of those in cameras.js. Nothing in this file waits before it is asked: a worker
 * that does so while it starts never hears what it was sent first. */
export async function engine(camera) {
  const { instance } = await WebAssembly.instantiate(await (await fetch(camera.at + "engine.wasm")).arrayBuffer(), { page: { now: () => performance.now(), rest() {} } });
  const core = instance.exports, wide = core.lab_wide(0), high = Math.round(wide * 2 / 3);
  if (core.lab_api() !== API) throw new Error("this page and this camera's engine don't belong together");
  const memory = () => new Uint8Array(core.memory.buffer);
  const put = (b) => { const at = core.lab_room(b.length + 1); memory().set(b, at); memory()[at + b.length] = 0; return at; };
  const cstr = (at) => { const m = memory(); let e = at; while (m[e]) e++; return dec.decode(m.subarray(at, e)); };
  const pixels = (at, w, h) => new ImageData(new Uint8ClampedArray(core.memory.buffer, at, w * h * 4).slice(), w, h);
  const textAt = core.lab_room(8192), dateAt = core.lab_room(32), errors = (n) => cstr(core.lab_error(n));

  let loaded = null, size = 0;
  const it = {
    core, memory, put, cstr, pixels, textAt,

    /* How wide its prints are, and how many of their dots go into one of these. */
    wide: (n = 0) => core.lab_wide(n) || wide,
    bigness: (w, h) => Math.min(wide / Math.max(w, h), high / Math.min(w, h)),

    /* The film that everything after this is on. Returns its length. */
    film(text) {
      if (text === loaded) return size;
      const b = enc.encode(text).subarray(0, 8191); loaded = text; size = b.length;
      memory().set(b, textAt); memory()[textAt + b.length] = 0;
      const bad = core.lab_film(textAt, b.length);
      if (bad) console.warn("the recipe has a mistake in line", bad);
      return b.length;
    },

    label(text, w, h) {                 /* rolled out flat; changes the film */
      core.lab_clear(); it.film(text);
      const at = core.lab_room(w * h * 4); core.lab_label(at, w, h);
      return pixels(at, w, h);
    },

    /* The grain of a photo: a raw's is the one that its camera gives it. */
    seed: (s) => (typeof s === "object" ? core.lab_seed(s.folder, s.number, s.adobe) : s),

    /* o: { ev, wb, even, grain, glow, stamp, quality, size }, ev in 1/100 stop; size: which of the camera's */
    settings(o) { core.lab_opts(Math.round(o.ev || 0), o.wb ? 1 : 0, o.even ? 1 : 0, o.grain === false ? 1 : 0, o.glow === false ? 1 : 0, o.stamp || 0, it.sizeOf(o)); },
    sizeOf: (o) => (core.lab_wide(o.size || 0) ? o.size || 0 : 0),

    /* One of its raws to a finished JPEG, as the camera does it. */
    develop(raw, text, o, seed) {
      core.lab_clear(); it.film(text); it.settings(o);
      const room = core.lab_print_room(it.sizeOf(o)), rAt = put(raw), pAt = core.lab_room(room), n = core.lab_develop(rAt, raw.length, pAt, room, o.quality || 92, it.seed(seed));
      const out = n > 0 ? memory().slice(pAt, pAt + n) : null; core.lab_clear();
      if (!out) throw new Error(errors(-n));
      return out;
    },

    /* The same, small and at once, turned as the camera was held. */
    look(raw, text, o, side = 240) {
      core.lab_clear(); it.film(text); it.settings(o);
      const rAt = put(raw), at = core.lab_room(side * side * 4), bad = core.lab_look(rAt, raw.length, at, side), im = bad ? null : pixels(at, core.lab_looked_w(), core.lab_looked_h());
      core.lab_clear();
      if (bad) throw new Error(errors(bad));
      return im;
    },
    turned: () => core.lab_turned(),
    date: () => cstr(core.lab_date()),

    /* What the film does to a plain print at `at`, or to a part of one: lighter
     * or darker, the date, the glow, the film's colors, and grain on top.
     * v: { ev, x0, y0, big, all: [w, h] of the whole print, which } */
    expose(at, w, h, o, v) {
      const big = v.big, x0 = v.x0 || 0, y0 = v.y0 || 0, which = v.which || 0;
      if (v.ev) core.lab_lighter(at, w * h, Math.round(v.ev));
      if (v.light) { if (o.glow === false) v.light = false; else core.lab_light(at, w, h, big, which); }
      if (o.stamp && v.date) {
        const [a, b] = v.all, turned = v.turned || (b > a ? 6 : 1), side = turned === 6 || turned === 8;
        const d = memory(); d.fill(0, dateAt, dateAt + 32); d.set(enc.encode(v.date).subarray(0, 19), dateAt);
        core.lab_stamp(at, w, h, x0, y0, big, Math.round(side ? b : a), Math.round(side ? a : b), o.stamp, dateAt, turned);
      }
      if (o.glow !== false) core.lab_glow(at, w, h, x0, y0, big, which);
      core.lab_colors(at, at, w * h);
      if (o.grain !== false) core.lab_grain(at, w, h, Math.round(x0), Math.round(y0), big, it.seed(v.seed || 1));
    },
  };
  core.lab_keep();
  return it;
}
