# Using it

Plug a card in and do nothing: that is fine. The app looks at it, which only reads, and says what is on it. Nothing is written before you have seen the plan and tapped a button.

Three pages: **Card**, **Builds** and **Help**. Settings are behind the sliders at the top. Tap a line with an ⓘ to read more about a word.

## Card

What is on the card, and the one thing that is worth doing next.

- **Photos** has a button for those that aren't on this phone yet, and *Choose photos*. Once all are on the phone, it says so.
- **Magic Lantern** shows the build, the camera and whether the card is bootable. Behind it: change the build, go back to the one from before, save it as a setup, settings, the *Bootable* switch, and the way to take it off.
- **Modules** switches the parts of Magic Lantern.
- **More**: recover deleted photos, a fresh start, the card test, check and repair, logs, and what kind of card it is.

The app doesn't look for faults by itself. If there are lost or deleted photos on a card, or if a computer finds something to complain about, it only matters when you ask: *More*, *Recover deleted photos* or *Check and repair*. Only what stops the camera is said on the first page.

## Set up a card

**Set up a card** goes through it step by step, and remembers where you were.

1. **Camera.** Choose it from the list, which knows the names in other countries. *Other camera* is for one that isn't on it. Say if Magic Lantern has run in it before.
2. **Firmware.** Which one the build needs, and where the camera shows it. If yours has another one, it stops here.
3. **Build.** The app has none inside. It takes them only from the people who make them: Magic Lantern's own page opens in the app, and what you tap there is kept and checked. For the EOS R and the first EOS 5D the newest build comes from GitHub with one tap. A zip that you have downloaded yourself works as well.
4. **Card.** What is on it, and if this camera can read it. It doesn't have to be formatted.
5. **The plan.** What is on the card now, what will be there, and what stays. Then *Install*.
6. **In the camera.** The steps for your camera, one after the other, to tick off with the camera in your hand.

The first EOS 5D needs Magic Lantern's installer file on the card once, and the EOS R has one step more: a card with a script of two lines turns on its boot flag, and shows first that the firmware is the right one of two.

## Copy photos

The button copies all that aren't on this phone yet. *Choose photos* lets you pick.

- **Every copy is compared.** It is written, read back from the phone, and compared with a second reading of the card. If they differ, it is made anew. For large clips the second reading can be switched off in the settings, to save time. The receipt says so then, and *Read it a second time* makes up for it.
- **What can't be read whole** is never counted as copied. It goes into an album of its own, *Camera card, damaged*, and can be tried again.
- **It goes on where it stopped,** if the cable or the card came loose. Nothing is copied twice.
- **On this phone** means that the copy is there now. If you delete it on the phone, the card's page counts it as new again.
- **Can I erase the card now?** on the receipt begins with yes or no, and looks at the whole card.
- **Where they go**: the gallery, album *Camera card*. Many Androids don't know CR3 files; those go to *Downloads*, into a folder of the same name. The parts of a raw clip stay together.

If the phone has too little room, the app says so before it begins.

## Fresh start

*More*, *Fresh start for this card*, for a clean card without losing anything. The order can't be changed:

1. All photos on the phone, compared with a second reading.
2. Your setup on the phone: build, modules and settings.
3. Other files that would be lost are named, and can be saved.
4. Only then the steps for formatting, in the camera. The app never formats.
5. Put the card back in, and your setup goes back on.

If a photo can't be read any more, you can go on without it, by its name.

## Change the build

- **What is on the card is kept on the phone first,** with its settings and films. *Go back to the one from before* puts it back. If it can't be kept, the app asks before it goes on.
- **Settings** stay for an update of the same kind. For another kind of build the switch is off, because old settings can confuse a new build; turn it on if you want them.
- **Filmback's films** of your own, or that you have changed, stay unless you say otherwise.
- **Your own modules** stay. One that asks for something the new build doesn't have is switched off, and the plan names it.
- While it writes, the card isn't bootable. The mark that lets the camera start comes back last. A card that was pulled out in the middle can't start half a Magic Lantern.
- A Magic Lantern that **somebody else has put there** stays as it is until you replace it. The app doesn't call it damaged.

**Remove from this card** takes away the files in the app's list on the card (`ML/MLM.TXT`) and the boot mark. What the app doesn't know stays, and it says how many files that are.

## Is it safe?

A page on what changes in the camera, what can go wrong, and the way back. On most cameras the boot flag comes first if you want it off, then Magic Lantern goes from the card, because what turns the flag off runs from the card. On the EOS R it is the other way round: its script needs a card without Magic Lantern.

## Builds

What can go on a card. It stays on the phone.

- **Builds** are zips as their makers made them. The app never changes one.
- **My setups** are yours: a build with your choice of modules, settings and files. The app takes modules (`.mo`), scripts (`.lua`), cropmarks (`.bmp`), fonts (`.rbf`) and films (`.flm`), and puts each where Magic Lantern looks for it.
- **Get a build** and **Add a file** bring new ones. Opening or sharing a zip or a module with this app does the same.
- **Share** makes one zip that opens in this app on another phone. Settings only go along if you switch that on.

## It doesn't start

*Help*, *It doesn't start*. The app goes through what a camera needs: the card's format, `autoexec.bin`, the boot mark, the camera and firmware the build is made for, modules that don't fit, a start that was cut off. A cross is most likely the reason, and *Put it right* leads to the plan. A question mark can only be answered in the camera, and the line says where.

**Switch all modules off** is the best test when the camera hangs. The app remembers which ones were on.

## Modules

Every module on the card, with a switch. **Add a module** takes a `.mo` file from the phone. The app compares what it asks for with what the Magic Lantern on the card has, and tells you if they don't fit.

A module's page also has its **versions**. *Replace it with a file* takes a newer `.mo`, shows both with what they say about themselves (version, build date, size, CRC), and swaps them when you tap. The switch stays as it was. The old one is kept on the phone, up to five of each module, and can be put back. Opening or sharing a `.mo` with the app does the same. A module you have replaced is yours.

**Find the bad module** halves them. First all are off. You try the camera, put the card back, and say if it still goes wrong. With each answer the app switches other ones on, until one is left: 8 modules take five starts at most, 16 take six. The search is kept with the card, so it can go on another day. At the end all but the bad one are on again. If it goes wrong with all of them off, no module is the reason.

**Optional**, at the end of the page, has modules for your camera that aren't on the card. Tap one to read what it does. Now that is [Filmback](https://github.com/au12/Filmback-EOSR) for the EOS R, which develops film-like prints in the camera: *Download the newest* fetches it, and the next page adds it to the Magic Lantern on the card. Take it off again on its page; what it has made stays. For the first EOS 5D there is [a Filmback that starts by itself](https://github.com/au12/Filmback-5DC).

## Logs and files

For whoever looks for a mistake in Magic Lantern or in a module of their own. It is under *More*. It only reads.

- **The list** has every text that was written on the card, the newest first: `.log`, `.txt`, `.csv`, `.json` and `.out` files at the top of the card and in `ML`, anything readable in `ML/LOGS`, and Filmback's report. Files that belong to the build aren't in it. After the first time you have saved them, those that are new are marked.
- **Save all logs** makes one zip in the downloads, folder *Camera files*: the logs in their folders, `ML/SETTINGS`, and `ABOUT.TXT` with the camera, its firmware, the build, every module with its size and CRC, and the names of all files in `ML` and `FILMBACK`. Of a log over 16 MB it takes the end. **Share** hands the same zip to another app.
- **Leave out names and serial numbers** is on from the start. Turn it off if the log is for yourself and has to be exact.
- **A tap on a log** opens it, with a search and line numbers. Lines that speak of an error stand out. Of a file over 512 KB the page shows the end; saving takes all of it.
- **All files on the card** is a simple browser. Photos are shown, and files that aren't text as their first 4096 bytes. Every file can be saved or shared, and every folder up to 100 MB as a zip.

Nothing can be deleted or changed there.

**Compare two sets of logs** shows what differs between a good start and a bad one. Keep the logs of a card on the phone under a name, and later choose two sets, or one and the card in the reader. The page lists the logs that aren't the same, the modules that are on, off or another version, and every setting that has changed. A tap on a log shows its lines: `−` is only in the first, `+` only in the second. Times and memory addresses don't count unless you want them to. Kept logs stay exact, with names and serial numbers, and never leave the phone.

## Card test

*More*, *Test the card*. It only reads.

- **Quick test**: samples from a hundred parts of the card, about 200 MB. **Read all of it** looks at every place and takes as long as the reader needs.
- **Places that can't be read**, and the files that lie there.
- **Reading speed**, in the middle and of the slowest part, beside what raw video asks for. A card writes slower than it reads, and a slow reader hides a fast card. The real number comes from the module Benchmarks in the camera.
- **Its real size.** Counterfeit cards often begin again at their real end. The app looks for that at 1, 2, 4 GB and so on. There may be others that it doesn't find.

## Recover deleted photos

*More*, *Recover deleted photos*. It reads the whole card, copies what you pick to the phone, and changes nothing on the card. 128 GB take half an hour or more, depending on the reader. Use it before new photos are taken on the card. Photos that are still in the card's folders are left out of the list. What was found stays there if the card comes loose.

## Check and repair

For a card that a camera or a computer has trouble with. Checking only reads. [What it repairs](repair.md)

- **Quick check** looks at the partition table, the boot sectors, the map of used space, every folder and every file. **With a full search** it looks into all space that no file owns, too, up to 10 seconds per GB on a damaged card.
- **What was found** stands in plain words, with what it is called among people who know file systems below it. Each part of the repair has a switch, but the file system is repaired as a whole, because its parts depend on each other.
- **Put lost photos back** and **deleted ones**: only if you want them. The ones you deleted on purpose come back, too.
- **The map of used space is wrong**: the camera could write new photos over lost ones. The app searches everything, or as much as it takes to free 10 GB; the rest stays reserved.
- **A part of the lists can't be read**: the app writes nothing then. Clean the contacts, try another reader, copy the photos.

## While it works

The page shows the step, how far it is and how much is left. **Details** opens the log, line by line, and the app remembers if you like it open. *Stop* ends the job; nothing on the card has been changed then. While the app is writing there is no *Stop*, but a job that is cut off can be finished or taken back.

The words on the left: `STEP` something new begins, `SCAN` how far it is, `FOUND` a problem, `PLAN` what would be written, `WAIT` the reader doesn't answer, `PROG` writing. *More*, *The app's own log* has the last job.

## Films

Only for cameras with Filmback: on the card's page if the card has it, and under *Builds* if your camera can have it.

- **The list** is the camera's, in its order. Drag the handle, or use the arrow keys on it. *Put this on the card* writes all changes at once. The camera reads up to 56 films, the EOS 5D with Filmback 0.5.0 or older 40.
- **Newer recipes.** If the app has a newer version of films on the card, one tap at the top takes them over. A film that you have changed stays as it is.
- **Your own films** stay on the phone when they go off a card. A `.flm` file that you open with *Add a file* is kept there, too.
- **The film creator** is [Filmback's Film Lab](https://au12.github.io/Filmback/), out of the app and without a network. *Develop* puts photos of the phone on a film, into the gallery album *Film prints*. *Make* has all the knobs, and *Save film* keeps the film and offers to put it on the card. *Camera* is the camera's own program with four photos to try it on. It needs Android System WebView 92 or later.
- Filmback 0.5.0 for the EOS 5D doesn't know every word of the newer films yet. They look a little different there, until 0.6.0 is on the card.

### A newer Filmback

1. Choose your camera, open *Get a build*, and tap *Download the newest*. The app fetches the newest release from GitHub (EOS R 8 MB, EOS 5D 0.2 MB) and checks that it is whole. It only looks when you tap.
2. The build opens. If a card is in the reader, the page shows what is on it, what is in the file, and what would change: the **program**, the **films** (how many are new, how many have a newer recipe), and on the EOS R **Magic Lantern**, if it differs.
3. If the EOS R's card has Magic Lantern but no Filmback, the same page adds it. An empty card gets everything with *Put on this card*.
4. Switch off what you don't want, and tap *Update the card*.

Photos, settings, your own films, films that you have changed or taken off, and the order you gave them stay. One tap undoes the update. The program and Magic Lantern go together if they need each other; the page says so. An older version can be put back the same way.

**Without a connection, or another version:** download the zip on any device from its page ([EOS R](https://github.com/au12/Filmback-EOSR/releases), [EOS 5D](https://github.com/au12/Filmback-5DC/releases)). Take the one called `Filmback-…`, not *Source code*, and leave it zipped. Open or share it with this app, or use *Add a file*.

`Filmback-Films-….zip` from [au12/Filmback](https://github.com/au12/Filmback/releases) has the films alone. It goes straight onto a card whose Filmback says its version (0.6.0 on the EOS 5D, 0.1.0 on the EOS R, and later).

## Help

A small book about Magic Lantern, inside the app: start here, in the camera, what you can do with it, when something is wrong, and every module in plain words. **Step by step in the camera** has the steps for the first start, formatting and turning the boot flag off, for your camera.

## Settings

- **Your camera** changes the choice, and says if Magic Lantern has run in it.
- **Read large clips twice** when copying.
- **Card reader** says whether one is connected, and how to do it.
- **Practice card** is a card that isn't real, to try everything.
- **Undo the last change** puts the card back exactly as it was, as long as the camera hasn't written to it since.
- **Send a report** makes one text file with what was found, every line of the log and the last commands to the reader. No photos, no names, no serial numbers.
- **About** has the version, and who made what.
