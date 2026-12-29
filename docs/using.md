# Using it

Nothing starts by itself, and nothing is written before you have seen it and tapped *Write the changes*.

## The first page

It shows what is connected and what can be done next. Below the button:

- **Photos** copies them to the phone. It works before a check, too.
- **Modules** switches the parts of Magic Lantern.
- **Log** has every line of the last job.
- **More** has everything else.

## Options

Before the check:

- **Quick check** looks at the partition table, the boot sectors, the map of used space, every folder and every file. It also looks for lost photos, but only for some seconds.
- **Quick check and full search** looks into all space that no file owns, too. On a damaged card up to 10 seconds per GB.
- **Camera** is found from the photos on the card. Choose it yourself if there are none.
- **Install**: Magic Lantern with Filmback, Magic Lantern alone, your own zip, or nothing.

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

- **Boot flag** marks the card, or takes the mark away.
- **Undo the last change** puts the card back exactly as it was, as long as the camera hasn't written to it since.
- **Prepare an EOS R** is for a camera that has never run Magic Lantern. It needs a spare card of 32 GB or less, formatted in the camera. The camera runs Canon's own script and changes one switch in itself, the same one that Magic Lantern's installers use. The app only writes the card.
- **Send this app's report** makes one text file with what was found, every line of the log and the last commands to the reader. No photos, no names, no serial numbers.
- **Send Filmback's report** sends the one that Filmback has written on the card.
