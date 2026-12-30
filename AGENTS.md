# Working on Magic Lantern Mobile

**The goal:** the easiest way to put Magic Lantern on a card and to manage it, from an Android phone, for a beginner too: what is happening, and what things do. Repairing a card without losing a photo is a feature most people never need, and has to be just as sure. Read `docs/development.md` and `docs/repair.md` first.

## Never

- **Never write to a sector that belongs to a photo,** and never delete, move onto or shorten one. `Checkup` proves it before each write; that proof stays.
- **Never write to a card except through `Journal`** (`Commit.kt`): planned in memory, checked, old state saved on the phone, written, read back.
- **No formatting.** Adam asked for repairs "without formatting or wiping any data". An app that can't format can't do it by accident.
- **The internet for one thing only: getting a build, on a tap.** The newest Filmback from GitHub, and Magic Lantern's own page, which opens in the app. `Fetch.kt` fetches, and refuses every site but those two; `WebPage` shows that page and sends all others to the browser. It never looks by itself, and sends nothing about the phone, the card or the person. From GitHub it keeps only what has the size and the sum that GitHub names. The film creator can't reach the net. Magic Lantern's site has a bot check: a person answers it in the page, and nothing here works around it.
- **Never commit Canon's code,** a real camera's raw, or a report with somebody's names or serial numbers.
- **`filmlab/lab` is never changed by hand.** `tools/filmlab.py` makes it out of au12/Filmback; what has to differ in the app is a line in there.
- **No build of any kind in the app.** Adam, 2026-12-30: "Magic lantern should not ship with any build in the app (always point to the proper GitHub or official ML location to retrieve the proper build". The releases in `core/src/test/kits` are for the tests only. The practice card's Magic Lantern is made of names (`Practice`).

## How it should stay

Adam's words on 2026-12-29, for 1.0: "repairing should be considered just a feature most people won't need to use. The new primary focus … needs to be Magic Lantern Install and management, debugging … fun animations tastefully and some way of knowledge base … a beginner needs to be able to use this and get a good understanding of what is being accomplished and what things do."

On 2026-12-28, after trying 0.1.0: "technical options on what the user chooses to proceed with instead of automatic starting of a process", "verbose details like a terminal output", "slightly less playful and more professional (and accurate with depictions)", "as foolproof as possible". And: what Android does to an EOS R card is his "primary concern and really only use case right now".

- **Plugging in a card and doing nothing is fine.** Adam, 2026-12-30: "I should be able to plug in a card and decide not to do anything". The app looks at it (`Glance`), which only reads and doesn't search for faults. Writing takes a look at the plan and a tap.
- **Repair and recovery only when somebody asks,** under *More*. Lost, deleted or older photos are never mentioned on the first page. Only what stops the camera is.
- **A photo counts as copied only if it is whole,** was read back, and is on the phone now. Never call a card safe to erase otherwise, nor if a part of its folders can't be read.
- **Formatting steps show only once the photos are safe** (his choice on a card, 2026-12-30). What the card doesn't give back any more can be given up, by name.
- **Settings when the build changes:** kept for an update of the same kind, else fresh, with the choice to keep them, custom modules, and Filmback's films that the new build doesn't have (his words, 2026-12-30).
- What is on a card is kept on the phone before another build takes its place. If it can't be, ask.
- The card is made bootable last (`Journal`, `veil`), so that half a Magic Lantern never starts.
- Proper terms, never avoided, with a tap to read more (`Explain`, `What`).
- **Whatever runs is seen:** the step, the time, and the log behind *Details*, which stays open for whoever opened it. A silent reader is always said. Nothing may run longer than some seconds without a `Trace.beat`, and everything but writing can be stopped.
- **What takes minutes is a choice,** with its time on the button.
- The next step is the big button; other ways out stand below it. Parts of a repair have switches in the review, but the file system is repaired as a whole.
- The plain words first, below them what it is called among people who know file systems (`Finding.tech`).
- No faces, no confetti, no hopping. Phone, reader, SD and CF cards are drawn as they really are: a reader plugs into the bottom of the phone, the EOS 5D takes CompactFlash. The lantern of the icon throws its beam into a thin aperture with the labelled card in it, right in the middle; a badge and a ring say how things are. Adam asked for that picture on 2026-12-29. The lantern's own design isn't changed.
- What Android does comes first in tests: `AndroidTest`, and `DamageTest.android*`, with the programs that Android itself uses.
- Honest about what can't be done: a card that a phone has encrypted for itself, a worn-out one.
- *Boot flag off*, *not set up yet* and *broken* are three different things. Only the last one is called a problem.
- Neutral grays, one warm color, letters in Barlow, the log in a monospaced one. Light and dark.
- A file on a card is only replaced or taken away if the app's own list (`ML/MLM.TXT`) or a known build says that it is the app's, and nobody has changed it. Another Magic Lantern stays until somebody chooses to replace it, and is never called damaged.
- What a camera is for and which firmware is never guessed: the files beside the modules say it, or the person.
- Builds come from their makers' own page, opened in the app, with the browser and *I have the zip* as the other ways (Adam, 2026-12-30: "if possible would be great, have the guided manual download as the fallback").
- 2.0 was worked out with six agents: two who know Magic Lantern, three who don't, one for the design. What they agreed on is in `docs/development.md`.
- What a camera needs once, by camera, is in `InCamera`. If the app doesn't know a proven way, it says so and links to the build's page.
- **No camera is called by its name, and Filmback isn't spoken of, before somebody has chosen that camera** from the one list (`CameraField`), which ends with *Other camera*. Adam's words on 2026-12-29: "to make this app universal, it should not call out a specific camera at all (unless selected by the user from a dropdown of supported cameras [including other option for unsupported cameras that it could still work for])". `UiState.named` and `the()` are for that. A card that says something else goes before the choice.
- Filmback is an optional module at the end of *Modules*, "not to be prominent in the app". It is downloaded on its page or in *Get a build*, and added to the Magic Lantern on the card.
- A Filmback release from GitHub is recognized by `FILMBACK/VERSION.TXT` and can go on a card whole or in parts: program, films, Magic Lantern (Adam, 2026-12-30). An update never touches own or changed films, their order, or settings, and never leaves a program beside a Magic Lantern that it doesn't run with.
- Settings are one short list, each line with how things stand.
- *Logs and files* (`Files.kt`) only reads. Nothing is deleted there: what is on a card and isn't the app's stays. What is shared leaves out names and serial numbers unless somebody turns that off. Adam wants it for debugging modules (2026-12-29).
- Of 1.2, ordered by Adam on 2026-12-29: swap a module, find the bad one, compare logs, card test, only new photos, film shelf with the film creator. The card test never writes, and says that it can't measure writing. A module that goes is kept on the phone. Films are shown only if the camera or the card has Filmback (`UiState.filmy`).
- `Learn.kt` says only what is known. What is true for some cameras only, says so.
- A new kind of damage gets a case in `DamageTest` first, then its repair.
- `Bench` with the pretend reader (`BenchTest`) is the only way to try the whole app without a phone. When a real reader does something new, teach `FakeReader` first.
- The icon is a black SD card with its nine real contacts, a black lantern that throws its light at them, in the bright opening of an aperture with nine thin leaves; the card is as large as the opening allows (Adam, 2026-12-29). The leaves don't touch the card, and nothing on it has a face. Adam picked it on 2026-12-28. Change `tools/icon.py`, never the pictures.
- `versionCode` comes from `VERSION`.
- Recipes are CC BY-SA 4.0, the app is GPL 3.

## Before a push

`./gradlew :core:test :app:testDebugUnitTest :app:lintDebug`. After a change to a page, `tools/pictures.sh`, and look at them, small and wide too. CI doesn't run on a push.

## Adam's to decide

- Google wants makers of Android apps registered from 2027 on; he has to do that himself.
