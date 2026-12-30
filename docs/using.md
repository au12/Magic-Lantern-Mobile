# Using it

Nothing starts by itself, and nothing is written before you have seen it and tapped *Write the changes*.

## The first page

Without a card it asks for your camera, once, and has an explanation of how it works and a practice card. The list of cameras can be searched, by the names in other countries too; *Other camera* is for one that isn't on it. No camera is assumed before you choose. If a card turns out to be from another one, the app goes by the card and says so. With one, the lantern's picture shows how things are: dim before anything was read, a line of light over the card while it is checked, a ring for how far a job is, and a badge for the result.

- **Magic Lantern** has everything about what is installed: replace it, boot flag, settings, save it, take it off.
- **Modules** switches the parts of Magic Lantern.
- **Photos** copies them to the phone. It works before a check, too.
- **Card health** says how the card itself is doing. Repairs are there.
- **Log** has every line of the last job.

## Library

What can go on a card. It stays on the phone.

- **Builds** are zips as their makers made them. The app never changes one.
- **Bundles** are yours: a build with your choice of modules and your own files. The app takes modules (`.mo`), scripts (`.lua`), cropmarks (`.bmp`), fonts (`.rbf`) and films (`.flm`), and puts each where Magic Lantern looks for it.
- **Get a build** tells you which firmware your camera needs and opens the download page in your browser.
- **Add a file** takes a zip or a module. Opening or sharing it with this app from a browser or a file manager does the same. The camera comes from the files in the zip; if they don't say, the app asks you.
- **Share** makes one zip with the build in it. It opens in this app on another phone, and Magic Lantern Mobile's own list in it is plain text. Settings only go along if you switch that on.

## Install, replace, take off

Whatever you choose from the library, you see the plan first. A warning comes up if the newest photo on the card is from another camera, or was taken with another firmware than the build is made for.

- **Replacing** takes away what the app put there before, and only that. Files of your own stay, and settings too. A build keeps your choice of modules; a bundle brings its own.
- A Magic Lantern that **somebody else has put there** stays as it is until you replace it.
- **Taking it off** removes the files from the app's list on the card (`ML/MLM.TXT`) and the boot flag. What the app doesn't know stays, and it says how many files that are.
- **Settings** can be saved on the phone, and put on another card for the same camera.

After the first installation, **In the camera** has the last step. Say there if your camera has run Magic Lantern before; the app remembers it.

## It doesn't start

It goes through what a camera needs: the card's format, `autoexec.bin`, the boot flag, the camera and firmware the build is made for, modules that don't fit, a start that was cut off. A cross is most likely the reason, and *Put it right* leads to the plan. A question mark can only be answered in the camera, and the line says where.

**Switch all modules off** is the best test when the camera hangs. The app remembers which ones were on.

## Logs and files

For whoever looks for a mistake in Magic Lantern or in a module of their own. It is on the first page as soon as a card is in the reader, before any check, and later under *Magic Lantern* and in the settings. It only reads.

- **The list** has every text that was written on the card, the newest first: `.log`, `.txt`, `.csv`, `.json` and `.out` files at the top of the card and in `ML`, anything readable in `ML/LOGS`, and Filmback's report. Files that belong to the build aren't in it. After the first time you have saved them, those that are new are marked.
- **Save all logs** makes one zip in the downloads, folder *Camera files*: the logs in their folders, `ML/SETTINGS`, and `ABOUT.TXT` with the camera, its firmware, the build, every module with its size and CRC, and the names of all files in `ML` and `FILMBACK`. Of a log over 16 MB it takes the end. **Share** hands the same zip to another app.
- **Leave out names and serial numbers** is on from the start. Turn it off if the log is for yourself and has to be exact.
- **A tap on a log** opens it, with a search and line numbers. Lines that speak of an error stand out. Of a file over 512 KB the page shows the end; saving takes all of it.
- **All files on the card** is a simple browser. Photos are shown, and files that aren't text as their first 4096 bytes. Every file can be saved or shared, and every folder up to 100 MB as a zip.

Nothing can be deleted or changed there.

**Compare two sets of logs** shows what differs between a good start and a bad one. Keep the logs of a card on the phone under a name, and later choose two sets, or one and the card in the reader. The page lists the logs that aren't the same, the modules that are on, off or another version, and every setting that has changed. A tap on a log shows its lines: `−` is only in the first, `+` only in the second. Times and memory addresses don't count unless you want them to. Kept logs stay exact, with names and serial numbers, and never leave the phone.

## Learn

A small book about Magic Lantern, inside the app: start here, in the camera, what you can do with it, when something is wrong, and every module in plain words.

## Options

Before the check:

- **Quick check** looks at the partition table, the boot sectors, the map of used space, every folder and every file. It also looks for lost photos, but only for some seconds.
- **Quick check and full search** looks into all space that no file owns, too. On a damaged card up to 10 seconds per GB.
- **Camera** is the one you have chosen, unless the photos on the card say something else.
- **Magic Lantern** can be left out of the check. Then only the file system is looked after.

## The log

While something runs, the page shows the step, how long it has been at it, how much is left, and whether the reader answers. If it doesn't, the page says for how long and which command it was asked. *Stop* ends the job; nothing on the card has been changed then. While the app is writing there is no *Stop*, but a job that is cut off can be finished or taken back.

The words on the left: `STEP` something new begins, `SCAN` how far it is, `FOUND` a problem, `PLAN` what would be written, `WAIT` the reader doesn't answer, `PROG` writing.

## Review

- **Repair the file system** is done as a whole, because its parts depend on each other. Below each problem stands what it is called among people who know file systems.
- **Put lost photos back.** Off: their place stays reserved.
- **Put back deleted photos** is there if some are in the free space. The ones you deleted on purpose come back too.
- **Free space** that is marked as used, but holds nothing the app could find.
- **Remove empty phone folders.** They do no harm.
- **Install**, and **Set the boot flag.** Without the flag the camera starts as if Magic Lantern weren't there.

## When the app asks first

- **The map of used space is wrong.** The camera could write new photos over lost ones. The app searches everything, or only as much as it takes to free 10 GB; the rest stays reserved.
- **The card looks formatted.** No photo in a folder, but older ones in the free space. The app can find them and put them back into a folder.
- **Check incomplete.** A part of the card's lists can't be read. The app writes nothing then. Clean the contacts, try another reader, copy the photos.

## Photos

Everything on the card, newest first. The button copies all that aren't on the phone yet; tap photos to pick some. They go to the gallery, album *Camera card*, raws as they are. Most Androids don't know what a CR3 is and keep it out of the gallery; those go to the downloads, into a folder of the same name.

Each copy is read back from the phone and compared with what came off the card. A copy that isn't the same is made once more, and if that fails, too, it is thrown away and the app says so. The app remembers by name, size and time which photos it has copied. If only some are new, the page opens with those, and the first page has a button for them.

**Search for deleted photos** reads the whole card and copies what it finds to the phone. 128 GB take half an hour or more, depending on the reader. Use it before new photos are taken on the card.

## Modules

Every module on the card, with a switch. **Add a module** takes a `.mo` file from the phone. The app compares what it asks for with what the Magic Lantern on the card has, and tells you if they don't fit.

A module's page also has its **versions**. *Replace it with a file* takes a newer `.mo`, shows both with what they say about themselves (version, build date, size, CRC), and swaps them when you tap. The switch stays as it was. The old one is kept on the phone, up to five of each module, and can be put back. Opening or sharing a `.mo` with the app does the same. A module you have replaced is yours: checking the card doesn't call it damaged.

**Find the module that makes trouble** halves them. First all are off. You try the camera, put the card back, check it, and say if it still goes wrong. With each answer the app switches other ones on, until one is left: 8 modules take five starts at most, 16 take six. The search is kept with the card, so it can go on another day. At the end all but the bad one are on again. If it goes wrong with all of them off, no module is the reason.

**Optional**, at the end of the page, has modules for your camera that aren't on the card. Tap one to read what it does. Now that is [Filmback](https://github.com/au12/Filmback-EOSR) for the EOS R, which develops film-like prints in the camera: *Download the newest* fetches it, and the next page adds it to the Magic Lantern on the card. Take it off again on its page; what it has made stays. For the first EOS 5D there is [a Filmback that starts by itself](https://github.com/au12/Filmback-5DC).

## Card test

Under *Card health*. It only reads.

- **Quick test**: samples from a hundred parts of the card, about 200 MB. **Read all of it** looks at every place and takes as long as the reader needs.
- **Places that can't be read**, and the files that lie there.
- **Reading speed**, in the middle and of the slowest part, beside what raw video asks for. A card writes slower than it reads, and a slow reader hides a fast card. The real number comes from the module Benchmarks in the camera.
- **Its real size.** Counterfeit cards often begin again at their real end. The app looks for that at 1, 2, 4 GB and so on. There may be others that it doesn't find.

## Films

Only for cameras with Filmback: on the first page if the card has it, and in the library if your camera can have it.

- **The list** is the camera's, in its order. Drag the handle, or use the arrow keys on it. *Put this on the card* writes all changes at once. The camera reads up to 56 films, the EOS 5D with Filmback 0.5.0 or older 40.
- **Newer recipes.** If the app has a newer version of films on the card, one tap at the top takes them over. A film that you have changed stays as it is.
- **Your own films** stay on the phone when they go off a card. A `.flm` file that you open with *Add a file* is kept there, too.
- **The film creator** is [Filmback's Film Lab](https://au12.github.io/Filmback/), out of the app and without a network. *Develop* puts photos of the phone on a film, into the gallery album *Film prints*. *Make* has all the knobs, and *Save film* keeps the film and offers to put it on the card. *Camera* is the camera's own program with four photos to try it on. It needs Android System WebView 92 or later.
- Filmback 0.5.0 for the EOS 5D doesn't know every word of the newer films yet. They look a little different there, until 0.6.0 is on the card.

### A newer Filmback

1. Choose your camera, open *Get a build* in the library, and tap *Download the newest*. The app fetches the newest release from GitHub (EOS R 8 MB, EOS 5D 0.2 MB) and checks that it is whole. It only looks when you tap.
2. The build opens. If a card is in the reader and checked, the page shows what is on it, what is in the file, and what would change: the **program**, the **films** (how many are new, how many have a newer recipe), and on the EOS R **Magic Lantern**, if it differs.
3. If the EOS R's card has Magic Lantern but no Filmback, the same page adds it. An empty card gets everything with *Put it on the card*.
4. Switch off what you don't want, and tap *Update the card*.

Photos, settings, your own films, films that you have changed or taken off, and the order you gave them stay. One tap undoes the update. The program and Magic Lantern go together if they need each other; the page says so. An older version can be put back the same way.

**Without a connection, or another version:** download the zip on any device from its page ([EOS R](https://github.com/au12/Filmback-EOSR/releases), [EOS 5D](https://github.com/au12/Filmback-5DC/releases)). Take the one called `Filmback-…`, not *Source code*, and leave it zipped. Open or share it with this app, or use *Add a file*.

`Filmback-Films-….zip` from [au12/Filmback](https://github.com/au12/Filmback/releases) has the films alone. It goes straight onto a card whose Filmback says its version (0.6.0 on the EOS 5D, 0.1.0 on the EOS R, and later).

## Settings

- **Your camera** changes the choice. Below it, **Let it start from a card** says what a camera needs once before its first Magic Lantern.
- **It doesn't start** and **The camera doesn't see the card** help you find the reason.
- **Practice card** is a damaged card that isn't real.
- **Send a report** makes one text file with what was found, every line of the log and the last commands to the reader. No photos, no names, no serial numbers.
- **Card reader** says whether one is connected, and how to do it.
- **Undo the last change** puts the card back exactly as it was, as long as the camera hasn't written to it since.
- **About** has the version, and who made what.
