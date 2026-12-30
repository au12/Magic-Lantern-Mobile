<p align="center"><img src="icon.png" width="128" alt=""></p>
<h1 align="center">Magic Lantern Mobile</h1>
<p align="center">Installs and manages Magic Lantern on your camera's card, from an Android phone.<br>No computer, no formatting, no photo touched.</p>

<p align="center">
<img src="docs/screenshots/mobile-dark-15-fine.png" width="24%" alt="Magic Lantern is ready: the card in the light of a lantern">
<img src="docs/screenshots/mobile-dark-41-install.png" width="24%" alt="What happens now: files, boot flag, photos untouched">
<img src="docs/screenshots/mobile-dark-14-modules.png" width="24%" alt="Modules in plain words, each with a switch">
<img src="docs/screenshots/mobile-dark-30-learn.png" width="24%" alt="Learn: what Magic Lantern is and how to use it">
</p>

[Magic Lantern](https://magiclantern.fm) gives Canon cameras what Canon left out: focus peaking, raw histograms, time lapses, raw video and more. It starts from the memory card. This app puts it there, keeps it in order, and explains what is going on, also to somebody who has never heard of it.

> **What has been tried:** every step runs in tests with pretend card readers, thousands of damaged card images, and on Android 10 and 15 in an emulator. The files that come inside the app run in a real camera, from a card made on a Mac. Installing from this app has not been reported on any real camera yet. [Tell me](https://github.com/au12/Magic-Lantern-Mobile/issues) how it went, and copy your photos to the phone first; the app offers it.

## What it does

- **Installs Magic Lantern** for [21 Canon cameras](docs/cameras.md), and for others with your own zip. You choose yours once, from a list. It opens the Magic Lantern team's download page in your browser, takes the zip from there, and checks that it is whole and made for your camera and its firmware. For a few cameras the files are inside the app already.
- **Keeps a library.** Every build you add stays on the phone. Make bundles with your choice of modules, scripts and films, switch between them, and share them with a friend as one file.
- **Manages the card:** modules on, off, added and removed, with [optional ones](docs/using.md#modules) for cameras that can have them; replace a build, go back to an older one, or take Magic Lantern off; save its settings and put them back.
- **Finds out why it doesn't start.** The app goes through everything a camera needs, one by one, puts right what it can, reads Magic Lantern's crash logs, and can switch all modules off for a try.
- **Shows logs.** Everything that Magic Lantern and its modules have written on the card, to read, to search and to save as one zip, and [every other file](docs/using.md#logs-and-files) too.
- **Finds a bad module.** It [halves them](docs/using.md#modules) until one is left, compares the logs of a good and a bad start, and swaps one module for a newer build, with the old one kept.
- **Tests the card:** places that can't be read, how fast it reads, and whether its size is real. It [only reads](docs/using.md#card-test).
- **Explains it.** *Learn* has what Magic Lantern is, first steps in the camera, what each module does, and what to do when it hangs. It works without a connection.
- **Repairs cards,** if you ever need it: also what Android does to a camera card. [How it repairs](docs/repair.md)
- **Copies photos** to the phone, only the new ones if you like. It reads each copy back and compares it. It can search a card for deleted photos, too.
- **Films, for cameras with Filmback:** [download the newest](docs/using.md#a-newer-filmback) with one tap, put it on the card whole or in parts, sort the films, add your own, and [make new ones](docs/using.md#films) with the film creator, in the app and without a connection.
- **Never touches a photo.** It proves that before it writes, shows the plan first, reads back what it wrote, and can undo it. [Safety](docs/safety.md)

## What you need

- A phone or tablet with Android 10 or later.
- **A USB card reader.** The phone's own card slot doesn't work: Android gives no app direct access to it.

## Install

1. On the phone, open the [newest release](https://github.com/au12/Magic-Lantern-Mobile/releases/latest) and download the `.apk`.
2. Open it, and allow installing from your browser when Android asks.

## Use

1. Tap **Choose your camera**. If it isn't on the list, take *Other camera*. Then **Get a build**: for most cameras you download a zip in the browser, and open it with this app.
2. Plug the reader in **without the card**, and say yes when Android asks to open the app. Then slide the card in. If Android offers to set up or format it, say no.
3. Tap **Check card**. It only reads, and takes some seconds.
4. Tap **Put Magic Lantern on it**, look at what is going to happen, and tap **Install**.
5. Follow **In the camera**: most cameras need one more step there, once.

No card at hand? **Try it with a practice card** on the first page has one that isn't real.

[Every page explained](docs/using.md) · [When something doesn't work](docs/troubleshooting.md)

<p align="center">
<img src="docs/screenshots/mobile-light-76-start-bad.png" width="24%" alt="It doesn't start: the app shows what is wrong and puts it right">
<img src="docs/screenshots/mobile-light-51-library.png" width="24%" alt="The library with bundles and builds">
<img src="docs/screenshots/mobile-dark-32-topic-first.png" width="24%" alt="Your first five minutes">
<img src="docs/screenshots/mobile-dark-01-camera.png" width="24%" alt="The list of cameras, with one line for a camera that isn't on it">
</p>
<p align="center">
<img src="docs/screenshots/mobile-light-116-hunt-2.png" width="24%" alt="Find the bad module: take the card out, try the camera, answer">
<img src="docs/screenshots/mobile-light-122-test-bad.png" width="24%" alt="The card test on a card that is failing, with the photo in the bad place">
<img src="docs/screenshots/mobile-light-126-compare.png" width="24%" alt="Two sets of logs, with what differs">
<img src="docs/screenshots/mobile-light-130-films.png" width="24%" alt="Filmback's films, sorted by dragging">
</p>
<p align="center"><img src="docs/screenshots/tablet-15-fine.png" width="70%" alt="On a tablet"></p>

## What it can't do

- Download anything but Filmback. Builds and modules of others come through your browser.
- Turn on the switch in the camera that lets it start from cards. Magic Lantern's installer does that, in the camera.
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
