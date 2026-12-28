# Working on it

## What is where

- `core/`: everything about cards, plain Kotlin without Android.
  - `Blocks.kt`: sectors, and `Overlay`, where all changes happen first.
  - `Volume.kt`, `ExFat.kt`, `Fat32.kt`: files, folders and chains.
  - `Opening.kt`: the start of a card. `Doctor.kt`: the rest of the repairs. `Photos.kt`: is this a whole photo, and what is in it?
  - `Kit.kt`: what goes on a card, and modules. `Flags.kt`: Magic Lantern's mark.
  - `Checkup.kt`: all of it in the right order, with the proof that no photo is touched. `Commit.kt`: the one way onto a card.
  - `Reader.kt`: the USB card reader. `Practice.kt`: the practice card.
  - `src/fake`: a card reader as a program, for the tests.
- `app/`: Android. `Bench.kt` does the work, one thing after the other, and `State.kt` is all that a page can know. `ui/Stage.kt` draws the lantern and the card, `ui/Look.kt` has colors, buttons and signs, `ui/Pages.kt` the pages.
- `kits/`: the packages for the cards. `tools/icon.py` draws the icon, `tools/blank-cards.py` makes the freshly formatted cards, `tools/pictures.sh` takes the pictures.

## Build and test

    ./gradlew :core:test                    # needs exfatprogs and dosfstools for the second opinion
    ./gradlew :core:test -Dmlm.rounds=5000 -Dmlm.seed=77 --tests '*DamageTest*'
    ./gradlew :app:testDebugUnitTest :app:lintDebug
    ./gradlew :app:assembleDebug
    tools/pictures.sh                       # after a change to a page. Look at them

`core` builds without an Android SDK.

A failed round of `DamageTest` prints its number, and the same seed does the same damage again.

## A new camera

Add it to `Camera` in `State.kt` with a zip in `kits/`. A kit is a zip with a `card/` folder that is laid out as the card should be, or one with `autoexec.bin` at the top.

## Release

A commit on `main` that changes `VERSION` and adds a `## vX.Y.Z — YYYY-MM-DD` section to `CHANGELOG.md`. GitHub tests, builds, signs and releases it. `screens.yml`, started by hand, runs the released build on an emulator.
