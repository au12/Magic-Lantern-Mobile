<p align="center"><img src="icon.png" width="128" alt=""></p>
<h1 align="center">Magic Lantern Mobile</h1>
<p align="center">Installs and manages Magic Lantern on your camera's card, from an Android phone.<br>No computer, and no photo touched.</p>

<p align="center">
<img src="docs/screenshots/mobile-dark-40-6d.png" width="24%" alt="The card's page: its photos and its Magic Lantern">
<img src="docs/screenshots/mobile-dark-45-guide-6.png" width="24%" alt="Set up a card, step 5: the plan, before anything is written">
<img src="docs/screenshots/mobile-dark-14-modules.png" width="24%" alt="Modules in plain words, each with a switch">
<img src="docs/screenshots/mobile-dark-43-whole.png" width="24%" alt="All photos are safely on the phone">
</p>

[Magic Lantern](https://magiclantern.fm) gives Canon cameras what Canon left out: focus peaking, raw histograms, time lapses, raw video and more. It starts from the memory card. This app puts it there, keeps it in order, and explains what is going on, also to somebody who has never heard of it.

> **What has been tried:** every step runs in tests with pretend card readers, thousands of damaged card images, and on Android 10 and 15 in an emulator. Magic Lantern's own page couldn't be tried in a test, because it asks if you are a person. Installing from this app has not been reported on any real camera yet. [Tell me](https://github.com/au12/Magic-Lantern-Mobile/issues) how it went, and copy your photos to the phone first; the app offers it.

## What it does

- **Leaves a card alone** until you want something. Plug it in, see what is on it, take it out again: nothing was written.
- **Sets a card up, step by step,** for [21 Canon cameras](docs/cameras.md), and for others with your own zip: camera, firmware, build, card, plan, and then what to do in the camera. [How it goes](docs/using.md#set-up-a-card)
- **Takes builds only from their makers.** None is inside the app. Magic Lantern's own page opens in it, and Filmback comes from GitHub. The app checks that the zip is whole and made for your camera.
- **Copies photos you can trust.** Each copy is read back and compared with a second reading of the card. What isn't whole is never counted, and a loose cable costs nothing. *Can I erase the card now?* gets a yes or a no. [Copying](docs/using.md#copy-photos)
- **Changes the build safely.** What is on the card is kept on the phone first, with its settings, and one tap goes back to it. A card that was pulled out in the middle can't start half a Magic Lantern.
- **A fresh start for a card:** photos and setup on the phone first, then you format it in the camera, then the setup goes back on. [In that order](docs/using.md#fresh-start)
- **Manages it:** modules on, off, added and removed, with [optional ones](docs/using.md#modules) for cameras that can have them; setups of your own with modules, scripts and settings, to share as one file; and the way back to a camera without Magic Lantern.
- **Finds out why it doesn't start.** It goes through everything a camera needs, one by one, puts right what it can, reads Magic Lantern's crash logs, and can switch all modules off for a try.
- **Shows logs.** Everything that Magic Lantern and its modules have written on the card, to read, to search and to save as one zip, and [every other file](docs/using.md#logs-and-files) too.
- **Finds a bad module.** It [halves them](docs/using.md#modules) until one is left, compares the logs of a good and a bad start, and swaps one module for a newer build, with the old one kept.
- **Tests the card:** places that can't be read, how fast it reads, and whether its size is real. It [only reads](docs/using.md#card-test).
- **Explains it.** *Help* has what Magic Lantern is, first steps in the camera, what each module does, and what to do when it hangs. It works without a connection.
- **Recovers deleted photos and repairs cards,** if you ever ask for it: also what Android does to a camera card. [How it repairs](docs/repair.md)
- **Films, for cameras with Filmback:** [download the newest](docs/using.md#a-newer-filmback) with one tap, put it on the card whole or in parts, sort the films, add your own, and [make new ones](docs/using.md#films) with the film creator, in the app and without a connection.
- **Never touches a photo on the card.** It proves that before it writes, shows the plan first, reads back what it wrote, and can undo it. [Safety](docs/safety.md)

## What you need

- A phone or tablet with Android 10 or later.
- **A USB card reader.** The phone's own card slot doesn't work: Android gives no app direct access to it.

## Install

1. On the phone, open the [newest release](https://github.com/au12/Magic-Lantern-Mobile/releases/latest) and download the `.apk`.
2. Open it, and allow installing from your browser when Android asks.

## Use

1. Tap **Set up a card**, and follow it. It begins with your camera, and ends with Magic Lantern's menu on its screen.
2. When it asks for the card: plug the reader in **without the card**, and say yes when Android asks to open the app. Then slide the card in. If Android offers to set up or format it, say no.

Only want the photos? Plug the card in and tap **Copy the new ones**. No card at hand? **Practice first** has one that isn't real.

[Every page explained](docs/using.md) · [When something doesn't work](docs/troubleshooting.md)

<p align="center">
<img src="docs/screenshots/mobile-light-76-start-bad.png" width="24%" alt="It doesn't start: the app shows what is wrong and puts it right">
<img src="docs/screenshots/mobile-light-51-library.png" width="24%" alt="The library with bundles and builds">
<img src="docs/screenshots/mobile-dark-45-guide-7.png" width="24%" alt="What to do in the camera, step by step">
<img src="docs/screenshots/mobile-dark-19-fresh-steps.png" width="24%" alt="Fresh start: everything is safe, now format in the camera">
</p>
<p align="center">
<img src="docs/screenshots/mobile-light-116-hunt-2.png" width="24%" alt="Find the bad module: take the card out, try the camera, answer">
<img src="docs/screenshots/mobile-light-122-test-bad.png" width="24%" alt="The card test on a card that is failing, with the photo in the bad place">
<img src="docs/screenshots/mobile-light-126-compare.png" width="24%" alt="Two sets of logs, with what differs">
<img src="docs/screenshots/mobile-light-130-films.png" width="24%" alt="Filmback's films, sorted by dragging">
</p>
<p align="center"><img src="docs/screenshots/tablet-40-6d.png" width="70%" alt="On a tablet"></p>

## What it can't do

- Bring a Magic Lantern of its own. It opens the makers' pages and takes what you choose there; if a page doesn't work in the app, your browser does.
- Turn on the camera's boot flag. Magic Lantern's installer or Canon's own firmware does that, in the camera, and the app shows how.
- Format a card. The camera does it best.
- Resolve what a module needs from other modules, or edit Magic Lantern's settings one by one.
- Repair a card that a phone has **formatted as its own storage**. Android scrambles those. It can search them for older photos.
- Bring back photos that something else has been written over.
- Repair a worn-out card. It says so when a card doesn't keep what is written.
- Write raw video cards as Magic Lantern likes them for speed. Format cards in the camera.

## More

- [Using it](docs/using.md) · [Cameras](docs/cameras.md) · [How it repairs](docs/repair.md) · [Safety](docs/safety.md) · [Troubleshooting](docs/troubleshooting.md) · [Working on it](docs/development.md) · [What is inside](docs/third-party.md)
- [Changes](CHANGELOG.md) · [What may come](ROADMAP.md)

## License

[GPL 3](LICENSE). Not made by Canon, nor by the Magic Lantern team; please don't ask them for help with it. Canon and EOS are Canon's trademarks. Everything others have made is listed in [what is inside](docs/third-party.md).
