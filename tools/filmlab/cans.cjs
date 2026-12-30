/* Draws the cartridge of every film, as the Film Lab has them, for the app's own pages: cans.cjs SITE OUT
 * GPL-3.0-or-later. Part of Magic Lantern Mobile. */
const { chromium } = require("playwright"), http = require("http"), fs = require("fs"), path = require("path");
const [site, out] = process.argv.slice(2), types = { ".txt": "text/plain", ".js": "text/javascript", ".json": "application/json", ".wasm": "application/wasm", ".html": "text/html" };
(async () => {
  const server = http.createServer((q, a) => { const f = path.join(site, decodeURIComponent(q.url.split(/[?#]/)[0])); fs.readFile(f, (e, b) => { a.writeHead(e ? 404 : 200, { "content-type": types[path.extname(f)] || "application/octet-stream" }); a.end(b); }); }).listen(0, "127.0.0.1", async () => {
    const at = `http://127.0.0.1:${server.address().port}/`, b = await chromium.launch(), p = await b.newPage();
    await p.goto(at + "OFL.txt");
    const names = fs.readdirSync(path.join(site, "films")).filter((n) => n.endsWith(".FLM"));
    const all = await p.evaluate(async (names) => {
      const src = await (await fetch("lab.js")).text(), q = (n) => src.match(new RegExp(`\\./(${n}\\.js[^"]*)`))[1];
      const [can, eng, cams, rec] = await Promise.all(["can", "engine", "cameras", "recipe"].map((n) => import("/" + q(n))));
      const e = await eng.engine(cams.CAMERAS[cams.FIRST]), out = {}, w = 88, h = 126;
      for (const n of names) {
        const c = document.createElement("canvas"); c.width = w * 2; c.height = h * 2; const g = c.getContext("2d"); g.scale(2, 2);
        can.drawCan(g, 6, 2, h - 6, can.labelOf(e, rec.read(await (await fetch("films/" + n)).text()), 1024), 0);
        out[n] = c.toDataURL("image/webp", 0.86);
      }
      return out;
    }, names);
    fs.mkdirSync(out, { recursive: true });
    for (const [n, u] of Object.entries(all)) fs.writeFileSync(path.join(out, n.replace(".FLM", ".webp")), Buffer.from(u.split(",")[1], "base64"));
    console.log(names.length, "cartridges"); await b.close(); server.close();
  });
})();
