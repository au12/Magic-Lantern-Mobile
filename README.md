<p align="center"><img src="icon.png" width="128" alt=""></p>
<h1 align="center">Magic Lantern Mobile</h1>
<p align="center">Checks, repairs and sets up Magic Lantern cards from an Android phone.<br>No computer, no formatting, no photo lost.</p>

<p align="center">
<img src="docs/screenshots/mobile-dark-01-reader.png" width="24%" alt="Plug in your card reader">
<img src="docs/screenshots/mobile-dark-04-found.png" width="24%" alt="Three things to fix">
<img src="docs/screenshots/mobile-dark-05-fix.png" width="24%" alt="What is wrong, and what will be done">
<img src="docs/screenshots/mobile-dark-08-fixed.png" width="24%" alt="All fixed">
</p>

A card that has been in a phone can come back to the camera unreadable. This app talks to the card reader itself, so that Android leaves the card alone. It finds what is wrong and repairs only that.

> **This is a first version.** It has repaired thousands of damaged card images, but nobody has tried it with a real phone, reader and camera yet. Copy your photos to the phone first; the app offers it.

## What it does

- **Fix issues.** The start of the card, its lists, its folders, photos that no folder knows any more, the mark that makes the camera start Magic Lantern, missing or damaged files. [How it repairs](docs/repair.md)
- **Never touches a photo.** It proves that before it writes, keeps the old state on the phone, reads back what it wrote, and can undo it. If the cable comes out in the middle, it finishes the job afterwards. [Safety](docs/safety.md)
- **Sets up a card** with Magic Lantern and [Filmback](https://github.com/au12/Filmback-EOSR) for the EOS R, or with [Filmback for the first EOS 5D](https://github.com/au12/Filmback-5DC). Both are inside the app, so it works without a connection. Your own zip works too.
- **Modules** on, off, added and removed, with a check whether they fit.
- **Copies photos** to the phone's gallery, and searches a card for deleted ones.
- **Prepares an EOS R** that has never run Magic Lantern: checks its firmware, turns on its start-up switch.

## What you need

- A phone or tablet with Android 10 or later.
- **A USB card reader.** The phone's own card slot doesn't work: Android gives no app direct access to it.

## Install

1. On the phone, open the [newest release](https://github.com/au12/Magic-Lantern-Mobile/releases/latest) and download the `.apk`.
2. Open it, and allow installing from your browser when Android asks.

## Use

1. Plug the reader in **without the card**, and say yes when Android asks to open the app.
2. Slide the card in. If Android offers to set up or format it, say no.
3. Tap **Fix issues**, look at the list, tap **Fix it now**.
4. Tap **Take the card out**, and put it in the camera.

No card at hand? **Try it with a practice card** on the first page breaks one that isn't real.

[Every page explained](docs/using.md) · [When something doesn't work](docs/troubleshooting.md)

<p align="center">
<img src="docs/screenshots/mobile-light-04-found.png" width="24%" alt="In light colors">
<img src="docs/screenshots/mobile-dark-06-photos.png" width="24%" alt="Photos">
<img src="docs/screenshots/mobile-dark-09-modules.png" width="24%" alt="Modules">
<img src="docs/screenshots/mobile-light-11-more.png" width="24%" alt="More">
</p>
<p align="center"><img src="docs/screenshots/tablet-08-fixed.png" width="70%" alt="On a tablet"></p>

## What it can't do

- Repair a card that a phone has **formatted as its own storage**. Android scrambles those. It can search them for older photos.
- Bring back photos that something else has been written over.
- Repair a worn-out card. It says so when a card doesn't keep what is written.
- Write raw video cards as Magic Lantern likes them for speed. Format cards in the camera.

## More

- [Using it](docs/using.md) · [How it repairs](docs/repair.md) · [Safety](docs/safety.md) · [Troubleshooting](docs/troubleshooting.md) · [Working on it](docs/development.md) · [What is inside](docs/third-party.md)
- [Changes](CHANGELOG.md) · [What may come](ROADMAP.md)

## License

[GPL 3](LICENSE). Not made by Canon, nor by the Magic Lantern team; please don't ask them for help with it. Canon and EOS are Canon's trademarks. Everything others have made is listed in [what is inside](docs/third-party.md).
