# Changes

## v0.2.2 — 2026-12-28

A new icon. Nothing else in the app has changed since 0.2.1.

### Changed

- **The icon:** an SD card with a lantern, in the opening of a camera's aperture. No face any more. With themed icons switched on in Android, it comes in your phone's colors.

## v0.2.1 — 2026-12-28

A repair could leave all photos out of sight. If that happened to your card, check it again with this version. Until then, take no photos on it.

### Fixed

- **"It worked", but no photo came back.** On one real 32 GB card, the first sector and its copy were damaged, and another copy lay one sector beside its place. The app took it for the right one, read the whole card five sectors off, saw no photo, and put Magic Lantern into a new, empty folder structure. The photos themselves were still there. The app now looks at the card's own lists before it believes a first sector.
- **A card that was repaired like that** is recognized. The app finds the old folders, corrects the beginning of the card, and the photos are back in their folders with their names. Tried on a rebuilt image of that card, not on the card itself.

### Added

- **It stops when it recognizes nothing.** If much of a card is in use, but the app can't make out one photo or folder, it writes nothing and offers a search of every sector.
- **For a Mac:** a [script](https://github.com/au12/Magic-Lantern-Mobile/blob/main/docs/troubleshooting.md) that copies the photos off a card that has lost its folders. It only reads the card.

## v0.2.0 — 2026-12-28

The app no longer gets stuck looking for lost photos, does nothing before you ask for it, and shows what it is doing. It also looks for exactly what Android does to a camera card, tried with Android's own repair and format programs.

### Fixed

- **Stuck on "Looking for lost files".** The app searched the whole card by itself and didn't show how far it was. On a 128 GB card with a damaged map that takes about half an hour. The check now does a quick look only; a 128 GB test card with that damage is through in about 10 seconds. The long search is a choice, with its time on the button.
- **A reader that stops answering** ends the job after some seconds, and the app says so. Pulling the reader or the card ends it at once.
- **The report** has every line of the log now, also when the app was closed in the middle of something.
- **A photo folder that the card calls a file,** and a card whose main folder and map are both wiped, are repaired too.

### Added

- **What Android does to a card.** Android runs a repair of its own whenever a card is plugged in. Where it is unsure, it cuts photos and folders short, empties a photo or gives it a name that the camera doesn't show. The app takes that back. A card that Android has formatted is recognized, its older photos are never written over, and they can be put back into a folder.
- **A live log** like a terminal, while something runs and afterwards: each step, what the reader was asked, how long it has been waiting, and how much is left. It can be shared.
- **Options before the check:** quick or with a full search, which camera, what to install.
- **A review before anything is written,** with a switch for each part and the number of sectors. Without your tap nothing is written.
- **Stop** ends any check or search. Nothing on the card is changed then.

### Changed

- **A calmer look.** No faces and no confetti. Phone, reader and cards are drawn as they are, and the reader plugs into the bottom of the phone.

## v0.1.0 — 2026-12-28

The first version: repairs a camera card from the phone, without formatting it and without touching a photo, and puts Magic Lantern and Filmback on it. A test version: it has repaired thousands of damaged card images, but nobody has tried it with a real phone, reader and camera yet.

### Added

- **Fix issues.** Finds what keeps a card from working in the camera and repairs only that: the start of the card, its lists and folders, photos that no folder knows any more, the mark for Magic Lantern, missing or damaged files.
- **Everything can be taken back.** The old state is kept on the phone, everything written is read back, and a job that was cut off is finished afterwards.
- **Set up a card** for the EOS R (Magic Lantern 5.130 with Filmback's third test version) or the first EOS 5D (Filmback 0.5.0), without a connection. Your own zip works too.
- **Modules** on, off, added and removed, with a check whether they fit the Magic Lantern on the card.
- **Photos** copied to the phone's gallery, and a search for deleted ones.
- **Prepare an EOS R** that has never run Magic Lantern.
- **A practice card** to try all of it without a reader.
