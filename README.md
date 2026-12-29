<p align="center"><img src="icon.png" width="128" alt=""></p>
<h1 align="center">Magic Lantern Mobile</h1>
<p align="center">Checks, repairs and sets up Magic Lantern cards from an Android phone.<br>No computer, no formatting, no photo lost.</p>

<p align="center">
<img src="docs/screenshots/mobile-dark-03-connected.png" width="24%" alt="A card is connected. Nothing has been read or changed yet">
<img src="docs/screenshots/mobile-dark-07-searching.png" width="24%" alt="Every step in a live log">
<img src="docs/screenshots/mobile-dark-10-review.png" width="24%" alt="What would be changed, with a switch for each part">
<img src="docs/screenshots/mobile-dark-13-verified.png" width="24%" alt="Repaired and verified">
</p>

A card that has been in a phone can come back to the camera unreadable. This app talks to the card reader itself, so that Android leaves the card alone. It shows what is wrong, and repairs what you choose.

> **This is a test version.** It has repaired thousands of damaged card images, also after Android's own repair and format programs had been at them. No repair of a real card has been reported yet. Copy your photos to the phone first; the app offers it.

## What it does

- **Repairs what a phone did to the card.** The start of the card, its map and folders, photos that were cut short or that no folder knows any more, the boot flag, missing or damaged files. [How it repairs](docs/repair.md)
- **Does nothing by itself.** Checking only reads. You see what was found and what would be written, and choose.
- **Shows what it is doing** in a live log, down to the command that the reader is working on.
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
3. Tap **Check card**. It only reads, and takes some seconds.
4. Tap **Review the repair**, choose, and tap **Write the changes**.
5. Tap **Release card**, and put it in the camera.

No card at hand? **Try it with a practice card** on the first page has a damaged one that isn't real.

[Every page explained](docs/using.md) · [When something doesn't work](docs/troubleshooting.md)

<p align="center">
<img src="docs/screenshots/mobile-light-05-found.png" width="24%" alt="In light colors">
<img src="docs/screenshots/mobile-light-04-options.png" width="24%" alt="Options">
<img src="docs/screenshots/mobile-dark-12-photos.png" width="24%" alt="Photos">
<img src="docs/screenshots/mobile-dark-14-modules.png" width="24%" alt="Modules">
</p>
<p align="center"><img src="docs/screenshots/tablet-05-found.png" width="70%" alt="On a tablet"></p>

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
