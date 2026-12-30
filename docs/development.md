# Working on it

## What is where

- `core/`: everything about cards, plain Kotlin without Android.
  - `Blocks.kt`: sectors, and `Overlay`, where all changes happen first.
  - `Volume.kt`, `ExFat.kt`, `Fat32.kt`: files, folders and chains.
  - `Opening.kt`: the start of a card. `Doctor.kt`: the rest of the repairs. `Photos.kt`: is this a whole photo, and what is in it?
  - `Cameras.kt`: the cameras, their firmware and cards. `Library.kt`: builds and bundles. `Kit.kt`: what goes on a card, and modules. `OnCard.kt`: install, replace, take off, with the list on the card. `Start.kt`: why it doesn't start. `Learn.kt`: the texts to read. `Flags.kt`: Magic Lantern's mark.
  - `Checkup.kt`: all of it in the right order, with the proof that no photo is touched. `Commit.kt`: the one way onto a card.
  - `Trace.kt`: the log, and `Watched`, which gives up on a card that fails again and again.
  - `Reader.kt`: the USB card reader. `Practice.kt`: the practice card.
  - `src/fake`: a card reader as a program, for the tests.
- `app/`: Android. `Bench.kt` does the work, one thing after the other, and `State.kt` is all that a page can know. `ui/Stage.kt` draws the lantern, the card and the reader, `ui/Look.kt` has colors, buttons and signs, `ui/Frame.kt` the four tabs and the way between pages. The other files have a page or two each.
  - `Hunt.kt`: which module makes trouble. `Notes.kt`: what a module says about itself, and the old ones on the phone. `Compare.kt`: two sets of logs. `Probe.kt`: the card test. `Films.kt`: Filmback's shelf. `Release.kt`: a release of Filmback, its version, and an update in parts. `ReleaseTest` also tries the real zips in the folder `FILMBACK_RELEASES`, if that is set.
  - A release says what it is in `FILMBACK/VERSION.TXT`: `Filmback` in the first line, then `version`, `camera` (`5D`, `R`, or `any` for films alone), `firmware`, `films`, `lantern`, `source`. Older zips are known by their name. The camera repositories make that file; agree with them before it changes.
- `Fetch.kt` in the app: the newest release of Filmback from GitHub, the only thing that uses the internet. `BenchTest.downloads` tries every way it can go wrong with a pretend GitHub.
- `filmlab/lab`: au12/Filmback's Film Lab, made by `tools/filmlab.py ../filmback`. Never change it by hand. `Lab.kt` is what its page can ask of the phone, `ui/FilmPages.kt` shows it.
- `kits/eosr.zip`: Magic Lantern for the EOS R, made by `tools/kit.py` out of a release of Filmback. `core/src/test/kits` has whole releases of Filmback and older recipes, only for the tests. `tools/icon.py` draws the icon, `tools/blank-cards.py` makes the freshly formatted cards, `tools/pictures.sh` takes the pictures. `tools/mac-rescue.pl` copies photos off a card on a Mac, without the app.

## Build and test

    ./gradlew :core:test                    # needs exfatprogs, dosfstools and gdisk
    ./gradlew :core:test -Dmlm.rounds=5000 -Dmlm.seed=77 --tests '*DamageTest*'
    ./gradlew :core:test -Dmlm.seed=77 -Dmlm.only=59 --tests '*DamageTest.exfatMany'     # one card, with its log
    ./gradlew :app:testDebugUnitTest :app:lintDebug
    ./gradlew :app:assembleDebug
    tools/pictures.sh                       # after a change to a page. Look at them

`core` builds without an Android SDK.

A failed round of `DamageTest` prints its number, and the same seed does the same damage again.

## How long things take

A read through a USB reader takes about 1.7 ms, however short it is. `ScaleTest` counts them on a full 128 GB card. The quick check may take 5,000 looks at space without a file (`Doctor.LITTLE`), and everything longer has to be asked for (`Wish.search`). A step that can take more than a second calls `Trace.beat`, so that the page shows how far it is and *Stop* works.

A command that gets no answer for 6 seconds is tried once more, then the reader counts as stuck (`ReaderStuck`). `Bench` looks after each job from outside and writes a `WAIT` line after 3 seconds.

## A new camera

A line in `Cameras.kt`: its id as Magic Lantern writes it, the firmware its builds are made for, the kind of card, and what it writes into its photos in each region. `LibraryTest.cameras` looks for doubles. For a package inside the app, add a zip in `kits/` and a line in `Bench.BUILT_IN`. A kit is a zip with a `card/` folder that is laid out as the card should be, or one with `autoexec.bin` at the top.

## Release

A commit on `main` that changes `VERSION` and adds a `## vX.Y.Z — YYYY-MM-DD` section to `CHANGELOG.md`. GitHub tests, builds, signs and releases it. `screens.yml`, started by hand, runs the released build on an emulator.
