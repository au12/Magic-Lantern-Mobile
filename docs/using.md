# Using it

Nothing starts by itself, and nothing is written before you have seen it and tapped *Write the changes*.

## The first page

Without a card it offers Magic Lantern for your camera, an explanation of how it works, and a practice card. With one, the lantern's picture shows how things are: dim before anything was read, a line of light over the card while it is checked, a ring for how far a job is, and a badge for the result.

- **Magic Lantern** has everything about what is installed: replace it, boot flag, settings, save it, take it off.
- **Modules** switches the parts of Magic Lantern.
- **Photos** copies them to the phone. It works before a check, too.
- **Card health** says how the card itself is doing. Repairs are there.
- **Log** has every line of the last job.

## Library

What can go on a card. It stays on the phone.

- **Builds** are zips as their makers made them. The app never changes one.
- **Bundles** are yours: a build with your choice of modules and your own files. The app takes modules (`.mo`), scripts (`.lua`), cropmarks (`.bmp`), fonts (`.rbf`) and Filmback's films (`.flm`), and puts each where Magic Lantern looks for it.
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

**Switch all modules off** is the best test when the camera hangs. The app remembers which ones were on. Below are the logs that Magic Lantern writes after a crash, to read and to share.

## Learn

A small book about Magic Lantern, inside the app: start here, in the camera, what you can do with it, when something is wrong, and every module in plain words.

## Options

Before the check:

- **Quick check** looks at the partition table, the boot sectors, the map of used space, every folder and every file. It also looks for lost photos, but only for some seconds.
- **Quick check and full search** looks into all space that no file owns, too. On a damaged card up to 10 seconds per GB.
- **Camera** is found from the photos on the card. Choose it yourself if there are none.
- **What goes on the card** can be chosen before, too.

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

**Search for deleted photos** reads the whole card and copies what it finds to the phone. 128 GB take half an hour or more, depending on the reader. Use it before new photos are taken on the card.

## Modules

Every module on the card, with a switch. **Add a module** takes a `.mo` file from the phone. The app compares what it asks for with what the Magic Lantern on the card has, and tells you if they don't fit.

## More

- **Undo the last change** puts the card back exactly as it was, as long as the camera hasn't written to it since.
- **Prepare an EOS R** is for a camera that has never run Magic Lantern. It needs a spare card of 32 GB or less, formatted in the camera. The camera runs Canon's own script and changes one switch in itself, the same one that Magic Lantern's installers use. The app only writes the card.
- **Send this app's report** makes one text file with what was found, every line of the log and the last commands to the reader. No photos, no names, no serial numbers.
- **Send Filmback's report** sends the one that Filmback has written on the card.
