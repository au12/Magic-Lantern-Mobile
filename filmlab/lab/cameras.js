/* cameras.js - the cameras that have a Filmback.
 *
 * GPL-2.0-or-later. Part of Filmback. */

/* What the cameras say about themselves, by id: { name, models, raw, sizes, try, needs, page,
 * version, release, at }. release: the Filmback that people have on their camera and that makes
 * the same prints as this engine, or null. at: its folder on this page. */
export const CAMERAS = await (await fetch("cameras.json?1251319482")).json();
export const FIRST = Object.keys(CAMERAS)[0];
/* Which camera has made a raw that says this about itself, or nothing. */
export const cameraOf = (model) => Object.keys(CAMERAS).find((id) => CAMERAS[id].models.includes(model));
