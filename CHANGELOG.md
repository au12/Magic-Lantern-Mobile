# Changes

## v2.0.0 — 2026-12-30

A new app around the same engine. Plug a card in, see what is on it, and decide, also to do nothing. Copying photos, setting up a card and changing a build each have a path of their own, and repairing is there only when you ask for it.

**What has been tried:** everything runs in tests with pretend card readers, phones and cards that fail in every way we could think of, and on Android in an emulator. Magic Lantern's own page couldn't be tried in a test, because it asks if you are a person. No card has been set up for a real camera with 2.0 yet, and the steps in the camera are written from Magic Lantern's own instructions, not tried on each camera.

### Added

- **Set up a card, step by step.** Camera, firmware, build, card, plan, and then what to do in the camera, to tick off with the camera in your hand. It ends when Magic Lantern's menu is on its screen, and it remembers where you were.
- **Builds straight from their makers.** Magic Lantern's own page opens in the app, and what you tap there is checked and kept. Filmback comes from GitHub, as before. If the page doesn't work in the app, the browser and a zip you have downloaded are the other ways.
- **Fresh start for a card.** Photos and setup go to the phone first, other files are named, and only then come the steps for formatting in the camera. After it, your setup goes back on.
- **Is it safe?** What changes in the camera, what can go wrong, and the way back.
- **Go back to the build from before.** What is on a card is kept on the phone, with its settings, before another build takes its place. The app remembers it for each card.
- **What changed,** in a few lines after an install, and *Undo the last change* with its date on the card's page.
- **Can I erase the card now?** After copying, with a yes or a no that looks at the whole card.

### Changed

- **The card's page is quiet.** The app looks at a card by itself, which only reads, and says what is on it. Lost and deleted photos, checks and repairs are under *More*, for when you want them.
- **Copies are compared with a second reading of the card.** A photo that can't be read whole goes into an album of its own and never counts as copied. "On this phone" is looked up on the phone each time. A copy goes on where it stopped, and the parts of a raw clip stay together.
- **No build is inside the app any more,** also not Magic Lantern for the EOS R. What you have on a card or in the app stays.
- **Settings stay for an update of the same kind of build,** and start fresh for another kind, with a switch to keep them. Your own modules and films are named and stay.
- Three pages, *Card*, *Builds* and *Help*, and the settings behind the sliders. The log is behind *Details* while something runs, and stays open if you like it that way.

### Fixed

- **Photos with unreadable parts** counted as copied. They don't any more.
- **A photo that was deleted on the phone** still counted as copied.
- **Your Magic Lantern isn't called damaged** any more when it came from somewhere else than this app.
- **A card that was pulled out while a build was written** could start a half-written Magic Lantern. Now the card is made bootable last.
- **An install on a card with lost or deleted photos** ended with a hint to repair the card. Now it ends as an install, with the next step in the camera.
- A module of your own that doesn't fit a new build is switched off and named before you install, because it could keep all others from loading.

## v1.3.1 — 2026-12-30

A card reader that stops in the middle of a job is brought back, and the job goes on.

**What has been tried:** a pretend reader with the same fault, while checking and while writing. If it is enough for the real one that showed it isn't known yet.

### Fixed

- **"The reader has stopped answering".** The app gave up after a third of a second, and a check or a search had to begin again. Now it gives the reader a rest, connects to it anew and goes on at the same place, up to seven times. The log shows each try.

## v1.3.0 — 2026-12-30

The newest Filmback comes straight from GitHub with one tap, and goes on a card whole or in parts. It is no longer packed into the app, so a new one doesn't have to wait for a new app.

**What has been tried:** everything runs in tests with pretend card readers and cards, and the real download ran on Android 10, 14, 15 and 16 in an emulator. No update has been written to a real card yet.

### Added

- **Download the newest.** For the EOS R and the first EOS 5D, under *Get a build* or on Filmback's own page. The app looks only when you tap, and keeps the file only if it matches the checksum that GitHub gives. If something goes wrong, the page says what, and the browser is still another way.
- **Updates in parts.** Before anything is written you see which version is on the card, which one is in the file, and what would change. Take the program, the films and, on the EOS R, Magic Lantern together or one by one. Your settings, your own and changed films, those you took off, and their order stay. One tap undoes it.
- **Zips from GitHub are recognized.** Open or share a release of Filmback with the app, also the one with films alone, and it says the version and the camera.
- **Add Filmback to a card that has Magic Lantern,** on the EOS R, without setting the card up anew.

### Changed

- The app has the permission to use the internet now, for this download only. It sends nothing about you, your phone or your card. The film creator still works without a connection and can't use one.
- Filmback isn't in the app any more. What you have on a card or saved as a bundle stays as it is. Magic Lantern for the EOS R still comes with the app.

## v1.2.1 — 2026-12-30

Filmback's films are calmer: every one has the same, standard strength now, in the film creator and on the cards that you fill from the app.

### Added

- **Newer recipes for a card.** If films on a card have changed since, one tap on *Films* takes the new ones over. Films that you have changed or made yourself stay as they are.

### Changed

- 17 color films are at standard strength, as in the Film Lab online. Before, they were half as strong again, and Gold 200 and Portra 800 twice as strong.
- The Filmback that the app puts on a card still brings the films from before. Take the newer ones over on *Films*.

## v1.2.0 — 2026-12-29

Find out what goes wrong with Magic Lantern, know how good your card is, and, for cameras with Filmback, look after your films and make new ones on the phone.

**What has been tried:** everything runs in tests with pretend card readers and cards, and on Android 10 and 15 in an emulator, the film creator on Android 14 and 16. None of the new pages has been used with a real card and camera yet.

### Added

- **Replace one module.** Open or share a `.mo` file with the app, or choose it on the module's page. You see both versions with their build dates before anything is written. The old one stays on the phone and goes back with a tap.
- **Find the module that makes trouble.** The app switches half of them on, you try the camera and say how it went. 8 modules take five starts at most, 16 take six. You can go on another day.
- **Logs and files.** All logs of a card in one zip, to save or to share, with a page to read and search them. A simple browser shows every other file on the card. It only reads.
- **Compare two sets of logs.** Keep the logs of a good start, and see what is different in a bad one: lines, modules and settings.
- **Test the card.** Places that can't be read and the photos in them, reading speed beside what raw video asks for, and whether the card is as large as it claims. It never writes, so it can't tell how fast the card writes.
- **Only the new photos.** The app knows which ones it has copied, and offers the rest.
- **Films, for cameras with Filmback.** Sort them, take them off, add your own, and put it all on the card at once.
- **The film creator.** Filmback's whole Film Lab is in the app and works without a connection: develop photos of your phone on 35 films, make a film of your own, and send it to the card. It needs Android System WebView 92 or later.

### Changed

- Every copied photo is read back and compared with the card. One that isn't the same is copied again, and never counts as copied.
- The app is larger, because the film creator and its photos are in it.

### Fixed

- Searching the list of cameras for “EOS R” shows the EOS R first, and not every Rebel.
- A crash log on the card is shown with its right date.
- After Magic Lantern was taken off, a card with its old logs and settings no longer counts as ready.

## v1.1.0 — 2026-12-29

The app is for every camera now, and speaks of yours only after you have chosen it. Modules that only some cameras can have are optional, and settings have a page of their own.

**What has been tried:** everything runs in tests with pretend card readers and damaged card images, and in an emulator with Android 10 and 15. Adding the optional module from the phone hasn't been tried on a real card and camera yet.

### Added

- **One list of cameras.** Choose yours once, on the first page or in the settings. The list can be searched, also by names such as Rebel or Kiss. The app remembers it, and every page fits it.
- **Other camera.** For one that isn't on the list: bring a build made for it, and the app installs and manages it like any other.
- **Optional modules.** At the end of a card's modules are those that your camera can have and the card hasn't. Tap one to read about it and to add it. For the EOS R that is Filmback. It comes off again on the same page, and what it has made stays.
- **Settings** in place of *More*: your camera, help, and the app itself, in one short list where each line says how things stand.

### Changed

- No camera and no optional module is named before you have chosen that camera. If a card is from another one, the app goes by the card and says so.
- The Magic Lantern that comes with the app for the EOS R goes on the card without Filmback, unless you add it. A card that has Filmback keeps it.
- The practice card is from a made-up camera.
- The app's icon has thinner leaves and a larger card.

### Fixed

- A card no longer counts as not whole after you have taken a module off it.

## v1.0.0 — 2026-12-29

Magic Lantern from your phone: put it on a card, look after it, and learn what it does. For the EOS R and the first EOS 5D with Filmback, and for 28 more Canon cameras. The repair of version 0.2 is still here, and surer than before.

**What has been tried:** everything runs in tests with pretend card readers and damaged card images, and in an emulator with Android 10 and 15. Installing with this version hasn't been tried on a real card and camera yet. Copy your photos off a card first.

### Added

- **30 cameras.** Magic Lantern has builds for 21 of them; for the others it is still at its beginning, and the app says so. Choose yours or let the app find it from your photos. For the EOS R and the first EOS 5D, everything is in the app. For the others, the app opens the page with their builds in your browser, and takes over the zip that you download.
- **A library on the phone.** Builds, bundles and single modules, ready for any card. The app says which camera and firmware each one is for, and refuses one that belongs to another camera.
- **Bundles of your own.** A build with your choice of modules, scripts and settings, under a name of yours. Make one from a build, or from a card that works the way you like it. Share it as one file; whoever has the app opens it with a tap.
- **Modules, each explained.** Switch them on and off, add new ones, take them away. Each has a page that says what it does.
- **Learn.** What Magic Lantern is, what happens in the camera, the first evening with it, and what the words mean. The same pages open wherever a word like *boot flag* comes up.
- **"It doesn't start".** The app goes through everything a camera needs to start from a card, says what is wrong, and puts it right. A safe start switches all modules off, and back on afterwards.
- **Take it off again.** Magic Lantern can be removed or replaced by another build. Your photos and other files stay.
- **Settings of Magic Lantern** can be saved on the phone and put back.

### Changed

- **The first page** is about your camera and Magic Lantern. Checking and repairing are still there, one tap further.
- **The lantern** of the new icon lights the card on the first page. It shows what the app is doing: reading, writing, done, or something to look at.
- **Four places below:** Card, Library, Learn and More.

### Fixed

- **Photos you had deleted by mistake** could be written over when a module was added. New files now stay away from everything in the free space that looks like a photo, as long as there is other room.
- **Small cards.** Version 0.2 could make mistakes on cards of 2 GB or less.
- **A repair that was cut off** is recognized when the card comes back, and can be finished or taken back.
- **"3 photos found that no folder lists"** no longer shows after they have been put back.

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
