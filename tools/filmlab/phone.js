/* phone.js - what a browser gives the Film Lab, and the app has to: a place for files, and a way to share.
 * GPL-3.0-or-later. Part of Magic Lantern Mobile. */
(() => {
  const app = window.MobileLab, PIECE = 384 * 1024; /* a multiple of three, so that the pieces can be put together */
  const text = (b) => new Promise((yes, no) => { const r = new FileReader(); r.onload = () => yes(r.result.slice(r.result.indexOf(",") + 1)); r.onerror = () => no(r.error); r.readAsDataURL(b); });
  let turn = Promise.resolve();
  /* One after the other: the phone writes one file at a time. */
  const hand = (blob, name) => (turn = turn.catch(() => {}).then(async () => {
    if (!app) return;
    const id = app.begin(name, blob.size);
    for (let at = 0; at < blob.size; at += PIECE) if (!app.piece(id, await text(blob.slice(at, at + PIECE)))) throw new Error("the phone has no room for it");
    if (!app.end(id)) throw new Error("the phone can't keep it");
  }));
  window.phone = {
    save: (blob, name) => hand(blob, name).catch((e) => app && app.failed(name, e.message)),
    /* The film to begin with, if the app has one in mind. */
    first: () => (app && app.first()) || "",
    /* A film, with a word about cameras that are too old for it, and a picture of its cartridge. */
    film: (text, name, note, can) => app && app.film(text, name, note, can.slice(can.indexOf(",") + 1)),
    share: (link, name) => app && app.share(link, name),
    /* A whole roll goes to the gallery, one by one, and each print says which film it is on. */
    folder: () => ({ name: "", getDirectoryHandle: async (name, o) => { if (!o) throw new Error("none"); return {
      name, getFileHandle: async (file) => ({ createWritable: async () => { let all = null; return { write: async (b) => { all = b; }, close: () => hand(all, file.replace(/\.[^.]+$/, "") + " " + name + ".jpg") }; } }) }; } }),
  };
})();
