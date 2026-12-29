# Working on Magic Lantern Mobile

**The goal:** a card problem solved on the go, from the phone, without losing a photo. Then: the easiest way to put Magic Lantern and its modules on a card. Read `docs/development.md` and `docs/repair.md` first.

## Never

- **Never write to a sector that belongs to a photo,** and never delete, move onto or shorten one. `Checkup` proves it before each write; that proof stays.
- **Never write to a card except through `Journal`** (`Commit.kt`): planned in memory, checked, old state saved on the phone, written, read back.
- **No formatting.** Adam asked for repairs "without formatting or wiping any data". An app that can't format can't do it by accident.
- **No internet permission.** What goes on a card is in the app.
- **Never commit Canon's code,** a real camera's raw, or a report with somebody's names or serial numbers.
- **The kits stay as they were built.** A new one replaces the whole zip, and `docs/third-party.md` says which commit it is. Films are changed in au12/Filmback, Filmback in its camera's repository.

## How it should stay

Adam's words on 2026-12-28, after trying 0.1.0: "technical options on what the user chooses to proceed with instead of automatic starting of a process", "verbose details like a terminal output", "slightly less playful and more professional (and accurate with depictions)", "as foolproof as possible". And: what Android does to an EOS R card is his "primary concern and really only use case right now".

- **Nothing starts by itself.** A card that goes in is only named. Checking only reads. Writing takes a look at the plan and a tap.
- **Whatever runs is seen:** the step, the time, the reader's last answer, the log. Nothing may run longer than some seconds without a `Trace.beat`, and everything but writing can be stopped.
- **What takes minutes is a choice,** with its time on the button.
- The next step is the big button; other ways out stand below it. Parts of a repair have switches in the review, but the file system is repaired as a whole.
- The plain words first, below them what it is called among people who know file systems (`Finding.tech`).
- No faces, no confetti, no hopping. Phone, reader, SD and CF cards are drawn as they really are: a reader plugs into the bottom of the phone, the EOS 5D takes CompactFlash. The lantern stays small, as the app's sign.
- What Android does comes first in tests: `AndroidTest`, and `DamageTest.android*`, with the programs that Android itself uses.
- Honest about what can't be done: a card that a phone has encrypted for itself, a worn-out one.
- *Boot flag off*, *not set up yet* and *broken* are three different things. Only the last one is called a problem.
- Neutral grays, one warm color, letters in Barlow, the log in a monospaced one. Light and dark.
- A new kind of damage gets a case in `DamageTest` first, then its repair.
- `Bench` with the pretend reader (`BenchTest`) is the only way to try the whole app without a phone. When a real reader does something new, teach `FakeReader` first.
- The icon is a black SD card with its nine real contacts, a black lantern that throws its light at them, in the bright opening of an aperture with nine leaves. The leaves don't touch the card, and nothing on it has a face. Adam picked it on 2026-12-28. Change `tools/icon.py`, never the pictures.
- `versionCode` comes from `VERSION`.
- Recipes in the kits are CC BY-SA 4.0, the app is GPL 3.

## Before a push

`./gradlew :core:test :app:testDebugUnitTest :app:lintDebug`. After a change to a page, `tools/pictures.sh`, and look at them, small and wide too. CI doesn't run on a push.

## Adam's to decide

- Whether newer Filmback builds should come by themselves (needs internet).
- Google wants makers of Android apps registered from 2027 on; he has to do that himself.
