# Safety

**Photos**

1. All changes are made in the phone's memory first.
2. That new state is checked again from the start. It has to be free of trouble, and every photo has to lie on the same sectors as before, with none of them about to be written. If not, nothing is written at all.
3. The old and the new content of every sector that will change is saved on the phone.
4. The card is written: files first, then the lists that lead to them. Everything is read back past the reader's own memory. A card that doesn't keep what is written gets its old state back, and the app says that it is worn out.
5. If the card or the cable goes away in the middle, the app knows the card again, and finishes the job or takes it back.

The last five changes can be told apart by the card they belong to; the newest one can be undone.

**The camera.** The app never talks to it. The one lasting thing a camera can be asked to do is turning its start-up switch on or off, under *Prepare an EOS R*. Canon's own firmware does that, from a script of two lines, as Magic Lantern's installers have done it for years.

**Privacy.** The app has no permission to use the internet. Photos go to your gallery, and reports go where you send them.

**Tested**

- Thousands of card images damaged at random (`DamageTest`), then repaired and compared photo by photo. Linux's `fsck.exfat` and `fsck.vfat` have to agree that they are fine.
- A card reader as a program that stalls, muddles and forgets, and a cable that is pulled at any moment (`ReaderTest`, `BenchTest`).

**Not tested yet:** a real phone with a real reader. That list will be here as people report.
