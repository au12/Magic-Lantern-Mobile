/* screen.js - the EOS R on the Film Lab's page: its display, its buttons, and what lies in
 * front of it. Filmback runs in body.js. Closed, the page shows a photo, as the camera shows
 * what it sees.
 *
 * Every camera brings one of these. It fills an empty box, and gives back
 *     on(own)      the page shows it now; own: with the film on the bench in front
 *     off()        it doesn't any more
 *     film(text)   the film on the bench
 *     key(event)   a key was pressed while the page is at this camera: true if it took it
 *
 * GPL-2.0-or-later. Part of Filmback. */
const W = 1024, H = 682;
const K = { PREV: 1, NEXT: 2, LEFT: 3, RIGHT: 4, UP: 5, DOWN: 6, SET: 7, BACK: 8, INFO: 9, PLAY: 10, ZOOM: 11 }, DOWN = 32, UP = 34;
const SCENES = ["flowers", "hall", "bridge", "fireworks"];

const here = (f) => new URL(f, import.meta.url);
const BACK = `    <div class="back">
      <div class="lcdbox">
        <div class="screen">
          <img class="view" alt="">
          <div class="count"></div><div class="plate"></div>
          <canvas class="lcd" width="1024" height="682" tabindex="0" aria-label="The display of an EOS R with Filmback on it, drawn by the camera's own program"></canvas>
        </div>
      </div>
      <div class="controls">
        <button class="shutter" title="Take a photo (Space)"><i></i><span>Shutter</span></button>
        <div class="dial"><button data-k="PREV" title="Dial back ( , )" aria-label="Dial back"><svg viewBox="0 0 24 24"><path d="m15 5-7 7 7 7"/></svg></button><div class="ring"></div><button data-k="NEXT" title="Dial on ( . )" aria-label="Dial on"><svg viewBox="0 0 24 24"><path d="m9 5 7 7-7 7"/></svg></button></div>
        <div class="cross">
          <button data-k="UP" aria-label="Up"><svg viewBox="0 0 24 24"><path d="m6 15 6-6 6 6"/></svg></button>
          <button data-k="LEFT" aria-label="Left"><svg viewBox="0 0 24 24"><path d="m15 6-6 6 6 6"/></svg></button>
          <button data-k="SET" title="SET (Enter)">SET</button>
          <button data-k="RIGHT" aria-label="Right"><svg viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg></button>
          <button data-k="DOWN" aria-label="Down"><svg viewBox="0 0 24 24"><path d="m6 9 6 6 6-6"/></svg></button>
        </div>
        <div class="few"><button data-k="BACK" title="MENU (Esc)">MENU</button><button data-k="INFO" title="INFO (i)">INFO</button><button data-k="PLAY" title="Play (p)" aria-label="Play"><svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg></button><button class="trash" title="Trash opens and closes Filmback (Backspace)" aria-label="Trash: opens and closes Filmback"><svg viewBox="0 0 24 24"><path d="M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10.5 11v5M13.5 11v5"/></svg></button></div>
      </div>
    </div>
    <div class="camtext">
      <p>This is no picture of Filmback. It is the program that runs in the camera, with a card in your phone's memory. <b>Trash</b> opens and closes it, and the display takes your finger or your mouse.</p>
      <p class="try-only">Load a film, close Filmback, press the shutter a few times. Then open it again and develop.</p>
      <button class="take try-only">Save the prints on its card</button>
    </div>`;

/* more: { films(): [{ name, text }], save(prints), say(text) } */
export function camera(box, more) {
  box.classList.add("cam-eosr"); box.innerHTML = BACK;
  const $ = (s) => box.querySelector(s), lcd = $(".lcd"), g = lcd.getContext("2d"), view = $(".view"), count = $(".count"), plate = $(".plate");
  let worker = null, state = { open: false, is: 0, of: 0, film: "" }, scene = 0, named = "", timer = 0, left = 0, ring = 0, text = "";

  function on(mine) {
    if (worker) return;
    worker = new Worker(here("body.js"), { type: "module" });
    worker.onerror = (e) => more.say(e.message || "The camera doesn't start in this browser.");
    worker.onmessage = ({ data: d }) => {
      if (d.ready) fetch(here("raw/SAMPLE.NEG")).then((r) => r.arrayBuffer()).then((sample) => { worker.postMessage({ on: more.films(), sample }); if (text) worker.postMessage({ film: text }); worker.postMessage({ open: 0 }); if (mine) for (const k of [K.PREV, K.PREV]) worker.postMessage({ key: k, then: 1 }); });      /* the first time it opens on Gold 200; its own film lies two before that */
      if (d.picture) g.putImageData(new ImageData(new Uint8ClampedArray(d.picture), W, H), 0, 0);
      if (d.state) { state = d.state; show(); }
      if (d.taken) taken(d.taken);
      if (d.prints) more.save(d.prints);
    };
    look();
  }
  function show() { box.classList.toggle("open", state.open); box.classList.toggle("loaded", !!state.of || !!state.film); $(".take").disabled = false; }
  function look() { view.src = here(`view/${SCENES[scene]}.jpg`); }

  /* ---- closed: a photo, and the words after it */
  function quiet() { clearTimeout(timer); clearInterval(left); left = 0; count.classList.remove("on"); plate.classList.remove("on"); }
  function shoot() {
    on(); quiet();
    box.classList.add("dark"); setTimeout(() => box.classList.remove("dark"), 150);
    worker.postMessage({ shoot: here(`raw/${SCENES[scene]}.CR3`).href });
    scene = (scene + 1) % SCENES.length; setTimeout(look, 900);
  }
  function taken({ is, of, ready }) {
    if (is) {
      count.replaceChildren(...[["i", state.film !== named ? state.film : ""], ["b", String(is)], ["span", of ? "/" + of : ""]].filter(([, t]) => t).map(([tag, t]) => { const e = document.createElement(tag); e.textContent = t; return e; }));
      named = state.film; count.classList.add("on");
    }
    timer = setTimeout(() => {
      count.classList.remove("on");
      if (!ready || state.open) return;
      let s = 20; const say = () => { plate.innerHTML = `<b>Roll full. Develops in ${s} s.</b><span>Not now? Press any button.</span>`; };
      say(); plate.classList.add("on");
      left = setInterval(() => { if (--s > 0) say(); else { quiet(); worker.postMessage({ open: 1 }); } }, 1000);
    }, 2000);
  }

  /* ---- buttons */
  function press(k) {
    on();
    if (!state.open) { quiet(); return; }
    if (k === K.PREV || k === K.NEXT) { ring += k === K.NEXT ? 24 : -24; $(".ring").style.setProperty("--r", ring + "deg"); }
    worker.postMessage({ key: k });
  }
  /* a mouse leaves no button chosen: the keyboard is for the camera */
  box.addEventListener("click", (e) => { const b = e.target.closest("button"); if (b && e.detail) b.blur(); });
  for (const b of box.querySelectorAll("[data-k]")) b.onclick = () => press(K[b.dataset.k]);
  $(".trash").onclick = () => { on(); quiet(); worker.postMessage({ open: 0 }); };
  $(".shutter").onclick = shoot;
  $(".take").onclick = () => { on(); worker.postMessage({ take: true }); };
  const at = (e) => { const r = lcd.getBoundingClientRect(); return { x: Math.round((e.clientX - r.left) / r.width * W), y: Math.round((e.clientY - r.top) / r.height * H) }; };
  lcd.addEventListener("pointerdown", (e) => { if (!state.open) return; lcd.setPointerCapture(e.pointerId); worker.postMessage({ key: DOWN, ...at(e) }); });
  lcd.addEventListener("pointerup", (e) => { if (state.open) worker.postMessage({ key: UP, ...at(e) }); });
  $(".controls").addEventListener("wheel", (e) => { if (!e.target.closest(".dial")) return; e.preventDefault(); const t = performance.now(); if (t - (press.t || 0) < 90) return; press.t = t; press(e.deltaY > 0 ? K.NEXT : K.PREV); }, { passive: false });
  /* the keyboard, while the page is at the camera */
  const keys = { ArrowLeft: K.LEFT, ArrowRight: K.RIGHT, ArrowUp: K.UP, ArrowDown: K.DOWN, Enter: K.SET, Escape: K.BACK, ",": K.PREV, ".": K.NEXT, i: K.INFO, p: K.PLAY };
  const key = (e) => {
    if (e.ctrlKey || e.metaKey || e.altKey) return false;
    if (e.key === " ") { shoot(); return true; }
    if (e.key === "Backspace" || e.key === "Delete") { $(".trash").onclick(); return true; }
    const k = keys[e.key]; if (!k) return false;
    press(k); return true;
  };

  let later = 0;
  return {
    on, key, off() { quiet(); },
    /* the film on the bench: first on the camera's shelf */
    film(t) { text = t; if (!worker) return; clearTimeout(later); later = setTimeout(() => worker.postMessage({ film: t }), 250); },
  };
}
