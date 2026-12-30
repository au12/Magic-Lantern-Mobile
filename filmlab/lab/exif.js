/* exif.js - what a file says about its photo.
 *
 *     modelOf   which camera has made a raw
 *     dateOf    when a finished picture was taken
 *     notesFor  the notes that its print gets
 *
 * GPL-2.0-or-later. Part of Filmback. */
const dec = new TextDecoder("latin1");
const view = (b) => new DataView(b.buffer, b.byteOffset, b.byteLength);
const cut = (s) => s.replace(/\0[^]*$/, "").trim();

/* The lines of a folder in a TIFF: [tag, type, how many, where the value is]. */
const SIZES = [0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8];
function* lines(d, base, dir, le) {
  if (!dir) return;
  for (let i = 0, n = Math.min(200, d.getUint16(base + dir, le)); i < n; i++) {
    const p = base + dir + 2 + i * 12, type = d.getUint16(p + 2, le), count = d.getUint32(p + 4, le), size = (SIZES[type] || 1) * count;
    yield [d.getUint16(p, le), type, count, size > 4 ? base + d.getUint32(p + 8, le) : p + 8, size];
  }
}

/* The camera's name for itself, such as "Canon EOS 5D", or "" if it isn't there. b: the start of
 * the file, 64 KB are plenty. CR2, DNG, NEF, ARW and most others are TIFFs; a CR3 has one inside. */
export function modelOf(b) {
  const d = view(b);
  const tiff = (base) => {
    const le = b[base] === 0x49;
    for (const [tag, , n, at] of lines(d, base, d.getUint32(base + 4, le), le)) if (tag === 0x110) return cut(dec.decode(b.subarray(at, at + n)));
    return "";
  };
  try {
    if (dec.decode(b.subarray(4, 8)) !== "ftyp") return (b[0] === 0x49 && b[1] === 0x49) || (b[0] === 0x4D && b[1] === 0x4D) ? tiff(0) : "";
    const box = (from, to, name, inside) => {
      for (let at = from; at + 8 <= to;) {
        const n = d.getUint32(at), kind = dec.decode(b.subarray(at + 4, at + 8)); if (n < 8) return "";
        if (kind === name) { const got = inside(at + 8, Math.min(to, at + n)); if (got) return got; }
        at += n;
      }
      return "";
    };
    return box(0, b.length, "moov", (p, q) => box(p, q, "uuid", (r, s) => box(r + 16, s, "CMT1", tiff)));
  } catch { return ""; }                /* cut off, or not as it should be */
}

/* The notes in a JPEG: [its TIFF, how long]. */
function found(b) {
  const d = view(b);
  if (b.length < 4 || d.getUint16(0) !== 0xFFD8) return null;
  for (let at = 2; at + 10 < b.length && b[at] === 0xFF && b[at + 1] !== 0xDA; at += 2 + d.getUint16(at + 2))
    if (b[at + 1] === 0xE1 && dec.decode(b.subarray(at + 4, at + 8)) === "Exif") return [at + 10, at + 2 + d.getUint16(at + 2)];
  return null;
}

/* What goes into the notes of a print: the date, the camera, the lens, the exposure and the
 * place. Not the owner's name, not the serial numbers, not the maker's own notes, which can hold
 * both, and not the small picture of how it looked before. */
const MAIN = [0x10E, 0x10F, 0x110, 0x132], TAKEN = [0x829A, 0x829D, 0x8822, 0x8827, 0x8830, 0x8832, 0x9003, 0x9004, 0x9010, 0x9011, 0x9012, 0x9201, 0x9202, 0x9203, 0x9204, 0x9205, 0x9206, 0x9207, 0x9208, 0x9209, 0x920A, 0x9290, 0x9291, 0x9292, 0xA402, 0xA403, 0xA404, 0xA405, 0xA406, 0xA432, 0xA433, 0xA434];

function read(b) {
  const at = found(b), out = { main: [], taken: [], place: [], le: true, date: "" }; if (!at) return out;
  try {
    const base = at[0], part = b.subarray(0, at[1]), d = view(part), le = out.le = b[base] === 0x49;
    const take = (dir, want) => [...lines(d, base, dir, le)].filter(([tag, , , p, size]) => want(tag) && p + size <= part.length).map(([tag, type, count, p, size]) => ({ tag, type, count, bytes: part.slice(p, p + size) }));
    const first = d.getUint32(base + 4, le); let taken = 0, place = 0;
    for (const [tag, , , p] of lines(d, base, first, le)) { if (tag === 0x8769) taken = d.getUint32(p, le); if (tag === 0x8825) place = d.getUint32(p, le); }
    out.main = take(first, (t) => MAIN.includes(t)); out.taken = take(taken, (t) => TAKEN.includes(t)); out.place = take(place, (t) => t < 0x20);
  } catch { /* cut off: what is there already */ }
  const day = out.taken.find((t) => t.tag === 0x9003) || out.main.find((t) => t.tag === 0x132), s = day ? cut(dec.decode(day.bytes)) : "";
  out.date = /^\d{4}:\d\d:\d\d \d\d:\d\d:\d\d$/.test(s) ? s : "";
  return out;
}
export const dateOf = (b) => read(b).date;

/* A whole APP1 for a print of w x h, written anew, or nothing if the picture has no notes.
 * b: the start of the picture's file. */
export function notesFor(b, w, h) {
  const { main, taken, place, le } = read(b); if (!main.length && !taken.length && !place.length) return null;
  const enc = new TextEncoder(), num = (tag, type, v) => { const x = new DataView(new ArrayBuffer(type === 3 ? 2 : 4)); type === 3 ? x.setUint16(0, v, le) : x.setUint32(0, v, le); return { tag, type, count: 1, bytes: new Uint8Array(x.buffer) }; };
  const program = enc.encode("Filmback Film Lab\0");
  const folders = [[...main, num(0x112, 3, 1), { tag: 0x131, type: 2, count: program.length, bytes: program }, num(0x8769, 4, 0)], [{ tag: 0x9000, type: 7, count: 4, bytes: enc.encode("0232") }, ...taken, num(0xA002, 4, w), num(0xA003, 4, h)], place];
  if (place.length) folders[0].push(num(0x8825, 4, 0)); else folders.pop();
  for (const f of folders) f.sort((x, y) => x.tag - y.tag);
  /* one after the other: a folder, then the values that don't fit into it */
  let at = 8; const starts = folders.map((f) => { const s = at; at += 6 + f.length * 12 + f.reduce((n, t) => n + (t.bytes.length > 4 ? (t.bytes.length + 1) & ~1 : 0), 0); return s; });
  if (at > 65000) return null;
  const out = new Uint8Array(10 + at), d = new DataView(out.buffer, 10); out.set([0xFF, 0xE1, (at + 8) >> 8, (at + 8) & 255, 0x45, 0x78, 0x69, 0x66]);
  out.set(enc.encode(le ? "II" : "MM"), 10); d.setUint16(2, 42, le); d.setUint32(4, 8, le);
  folders.forEach((f, i) => {
    let p = starts[i], far = p + 6 + f.length * 12; d.setUint16(p, f.length, le); p += 2;
    for (const t of f) {
      if (t.tag === 0x8769 || t.tag === 0x8825) new DataView(t.bytes.buffer).setUint32(0, starts[t.tag === 0x8769 ? 1 : 2], le);
      d.setUint16(p, t.tag, le); d.setUint16(p + 2, t.type, le); d.setUint32(p + 4, t.count, le);
      if (t.bytes.length > 4) { d.setUint32(p + 8, far, le); out.set(t.bytes, 10 + far); far += (t.bytes.length + 1) & ~1; } else out.set(t.bytes, 10 + p + 8);
      p += 12;
    }
  });
  return out;
}
