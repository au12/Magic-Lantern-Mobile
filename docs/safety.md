# Safety

**Photos**

Checking only reads. Nothing is written before you have seen the plan and tapped *Write the changes*.

1. All changes are made in the phone's memory first.
2. That new state is checked again from the start. It has to be free of trouble, and every photo has to lie on the same sectors as before, with none of them about to be written. If not, nothing is written at all.
3. The old and the new content of every sector that will change is saved on the phone.
4. The card is written: files first, then the lists that lead to them. Everything is read back past the reader's own memory. A card that doesn't keep what is written gets its old state back, and the app says that it is worn out.
5. If the card or the cable goes away in the middle, the app knows the card again, and finishes the job or takes it back.

The last twelve changes can be told apart by the card they belong to; the newest one can be undone.

**The camera.** The app never talks to it. The one lasting thing a camera can be asked to do is turning its start-up switch on or off, under *Settings*, *Let it start from a card*, and only for cameras that need it that way. Canon's own firmware does that, from a script of two lines, as Magic Lantern's installers have done it for years.

**Privacy.** The app goes to the internet for one thing: when you tap *Download the newest* or *Look for a newer one*, it asks GitHub for the newest Filmback. It sends nothing about you, your phone or your card; GitHub sees the address of your connection, as with any page you open. What comes has to match the size and the SHA-256 sum that GitHub names, or it isn't kept. Photos go to your gallery, and reports go where you send them.

**Tested**

- Thousands of card images damaged at random (`DamageTest`), then repaired and compared photo by photo. Linux's `fsck.exfat` and `fsck.vfat` have to agree that they are fine.
- A card reader as a program that stalls, muddles and forgets, and a cable that is pulled at any moment (`ReaderTest`, `TroubleTest`, `BenchTest`).
- What Android does to a card, with its own programs: `fsck.exfat -y`, `mkfs.exfat` and `sgdisk` (`AndroidTest`, and `DamageTest` with Android's repair in between).
- The time that a full 128 GB card takes, counted command by command (`ScaleTest`).

- Random installs, replacements, removals and changes of modules on cards with photos and foreign files (`ChangeTest`, `StartTest`, `LibraryTest`): none of those files may go or move.

**Zips and bundles from others.** The app looks at what is inside before it keeps one. Files only go into Magic Lantern's and Filmback's own folders, and a file that looks like Canon's firmware is left out. But the app can't know what a program does in the camera: take builds and modules from people you trust.

**Real cards:** one was repaired with 0.2.0, and its photos were out of sight afterwards. 0.2.1 knows that damage and corrects it; so far that was tried on a rebuilt image of the card. On 2026-12-30, 1.3.0 checked the card itself: photos had been taken on it since, so it changes nothing and says to copy both sets with a search. The reader (14cd:1212) stopped answering twice on that day; versions after 1.3.0 bring it back by themselves, tried with a pretend reader that does the same.
