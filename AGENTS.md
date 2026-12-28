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

- One big button, and it is always the next step. Three tiles below. Everything else is under *More*.
- Findings are said in words that mean something to the person holding the camera, with what will be done about each. No jargon on the pages; details go into the report.
- The lantern, and the card with a face. Animations never make anybody wait, and stand still when the phone is set so.
- Honest about what can't be done: a card that a phone has formatted for itself, a worn-out one.
- *Asleep*, *not set up yet* and *broken* are three different things. Only the last one is called an issue.
- Black room, warm lamp, letters in Barlow, as on Filmback's cameras. Light and dark.
- A new kind of damage gets a case in `DamageTest` first, then its repair.
- `Bench` with the pretend reader (`BenchTest`) is the only way to try the whole app without a phone. When a real reader does something new, teach `FakeReader` first.
- `versionCode` comes from `VERSION`.
- Recipes in the kits are CC BY-SA 4.0, the app is GPL 3.

## Before a push

`./gradlew :core:test :app:testDebugUnitTest :app:lintDebug`. After a change to a page, `tools/pictures.sh`, and look at them, small and wide too. CI doesn't run on a push.

## Adam's to decide

- The icon and the look: he hasn't chosen between variants yet.
- Whether newer Filmback builds should come by themselves (needs internet).
- Google wants makers of Android apps registered from 2027 on; he has to do that himself.
