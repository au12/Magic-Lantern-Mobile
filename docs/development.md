# Working on it

## What is where

- `core/`: everything about cards, plain Kotlin without Android.
  - `Blocks.kt`: sectors, and `Overlay`, where all changes happen first.
  - `Volume.kt`, `ExFat.kt`, `Fat32.kt`: files, folders and chains.
  - `Opening.kt`: the start of a card. `Doctor.kt`: the rest of the repairs. `Photos.kt`: is this a whole photo, and what is in it?
  - `Cameras.kt`: the cameras, their firmware and cards. `Library.kt`: builds and bundles. `Kit.kt`: what goes on a card, and modules. `OnCard.kt`: install, replace, take off, with the list on the card. `Start.kt`: why it doesn't start. `Learn.kt`: the texts to read. `Flags.kt`: Magic Lantern's mark.
  - `Checkup.kt`: all of it in the right order, with the proof that no photo is touched. `Commit.kt`: the one way onto a card.
  - `Glance.kt`: the first look at a card, some hundred reads and no search. `Offload.kt`: photos to the phone, with everything that can go wrong. `InCamera.kt`: the steps in the camera.
  - `Trace.kt`: the log, and `Watched`, which gives up on a card that fails again and again.
  - `Reader.kt`: the USB card reader. `Practice.kt`: the practice card.
  - `src/fake`: a card reader as a program, for the tests.
- `app/`: Android. `Bench.kt` does the work, one thing after the other, and `State.kt` is all that a page can know. `ui/Stage.kt` draws the lantern, the card and the reader, `ui/Look.kt` has colors, buttons and signs, `ui/Frame.kt` the three tabs and the way between pages. `CardTab.kt` is the card's page, `GuidePages.kt` the setup step by step, *Is it safe?* and the fresh start, `PhotosPage.kt` copying and recovering, `PlanPages.kt` the plan and the repair. The other files have a page or two each.
  - `Hunt.kt`: which module makes trouble. `Notes.kt`: what a module says about itself, and the old ones on the phone. `Compare.kt`: two sets of logs. `Probe.kt`: the card test. `Films.kt`: Filmback's shelf. `Release.kt`: a release of Filmback, its version, and an update in parts. `ReleaseTest` also tries the real zips in the folder `FILMBACK_RELEASES`, if that is set.
  - A release says what it is in `FILMBACK/VERSION.TXT`: `Filmback` in the first line, then `version`, `camera` (`5D`, `R`, or `any` for films alone), `firmware`, `films`, `lantern`, `source`. Older zips are known by their name. The camera repositories make that file; agree with them before it changes.
- `Fetch.kt` in the app: the newest release of Filmback from GitHub, and a file from Magic Lantern's own page, which `WebPage` in `GuidePages.kt` shows. Nothing else uses the internet. `BenchTest.downloads` tries every way it can go wrong with a pretend GitHub. Magic Lantern's real page can't be tried in a test: it asks if you are a person.
- `Gallery.kt`: the phone's gallery and downloads, or a folder in the tests.
- `filmlab/lab`: au12/Filmback's Film Lab, made by `tools/filmlab.py ../filmback`. Never change it by hand. `Lab.kt` is what its page can ask of the phone, `ui/FilmPages.kt` shows it.
- `core/src/test/kits`: releases of Filmback and older recipes, only for the tests. `tools/icon.py` draws the icon, `tools/blank-cards.py` makes the freshly formatted cards, `tools/pictures.sh` takes the pictures. `tools/mac-rescue.pl` copies photos off a card on a Mac, without the app.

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

## How a write goes

`Overlay` holds the change, `Checkup` proves that no photo is touched, `Journal` saves the old state and writes. With `files = true` (install, repair, update) it writes the sectors with Magic Lantern's mark without it first, everything else after that, and the mark last: `Journal.veil`. Undo and a finished half go the same way. `ChangeTest.changedBuildCutOff` pulls the card out after every single write.

## What six people agreed on for 2.0

Two knew Magic Lantern well, three didn't, one knew only good design. They wrote what they would do, tried to break the drawings and then the pages, and voted.

- The card's page is quiet. No score, no warnings about old photos, one next step.
- Setting up is a path with an end: Magic Lantern's menu on the camera's screen.
- *Can I erase the card now?* gets a yes or a no.
- What can't be known isn't made up: no installer in a build means a link to its page, not steps that may be wrong.
- The big button is the safe one. Going on in spite of a warning is the small one.
- The words are Magic Lantern's own (build, boot flag, bootable, module), with a tap to read more.

## A new camera

A line in `Cameras.kt`: its id as Magic Lantern writes it, the firmware its builds are made for, the kind of card, and what it writes into its photos in each region. `LibraryTest.cameras` looks for doubles. What it needs once to start from cards goes into `InCamera.kt`, only if it is known. A kit is a zip with a `card/` folder that is laid out as the card should be, or one with `autoexec.bin` at the top.

## Release

A commit on `main` that changes `VERSION` and adds a `## vX.Y.Z — YYYY-MM-DD` section to `CHANGELOG.md`. GitHub tests, builds, signs and releases it. `screens.yml`, started by hand, runs the released build on an emulator.
