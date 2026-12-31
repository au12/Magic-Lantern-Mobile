# How it repairs

Under *More*, *Check and repair*, and only when you ask for it. It knows FAT32 and exFAT, which cameras use for cards up to 32 GB and above. Everything below is first done in the phone's memory. The card is written once, at the end.

| Trouble | What it does |
|---|---|
| The partition table is gone or wrong | Finds the file system and writes the entry again |
| The first sectors are damaged | Brings them back from the copy that the card keeps |
| A copy of the first sector lies in the wrong place, and the right ones are damaged | Looks where the card's own lists begin, and puts it back where it fits them |
| The card was written on as if it began some sectors earlier or later (the app 0.2.0 has done that) | The old folders say in which place they lie. The beginning is corrected, and photos and folders are where they were |
| The check number over the first sectors is wrong. Magic Lantern's mark is inside it, so a tool that sets the mark carelessly makes a card that no camera takes | Works it out again |
| The card was pulled out while in use | Marks it as put away |
| The two lists of what lies where disagree (FAT32) | Takes the better one, sector by sector |
| A file's chain is broken, too long, or runs into another one's | Measures what the file must be, and cuts or parts them. Photos win over anything else |
| A photo or a folder was cut short | Gives it back its full length, if its other part is still there |
| The card calls a folder a file | Says again what it is |
| The map of used space is wrong or gone | Draws it again. What wasn't searched stays reserved |
| Folders have damaged entries | Drops what is nonsense, keeps what makes sense |
| Photos are on the card, but in no folder | Looks for them where the map says that something is, and puts them back into `DCIM`, whole |
| A phone has left folders of its own, empty ones | Takes them away if you want. Folders with files in them stay |
| A phone has moved photos to `LOST.DIR` | Moves them back into `DCIM`, with a name that the camera reads |
| Magic Lantern's or Filmback's files are missing, damaged or of another version | Writes them again. Settings, films of your own, prints and your choice of modules stay |
| Something from an earlier start keeps modules from loading | Takes it away |
| The mark is missing | Sets it, in both copies on exFAT |

If much of the card is in use, and the app can't make out one photo or folder in it, then it must be wrong about the card. It writes nothing then, and offers a search instead.

It takes a file for a photo only if its inner structure is whole: every box of a CR3, every segment of a JPEG.

## What Android does to a camera card

This comes from [Android's source](https://android.googlesource.com/platform/system/vold/+/main/fs/Exfat.cpp), and the tests use the same programs (`AndroidTest`).

- **It repairs by itself.** Each time a card or a reader is plugged in, Android runs `fsck.exfat -y`, before anybody can say no. Where a chain looks broken, that cuts the file or the folder to whole clusters and calls the rest free. The card is "clean" afterwards, and the photos are cut. The app sees that a photo says it is longer, or that a folder is full to its last entry and goes on behind it, and joins them again.
- **It empties or renames photos.** If two files claim one place, that repair keeps the first and says that the other is empty. If two have one name, the second becomes `FILE0000001.CHK`, which no camera shows. The app gives the photo its place or a photo's name again.
- **It opens the card for writing.** Pulled out too early, the card stays marked as in use, with half-written lists.
- **It makes folders**: `Android`, `Music`, `Pictures`, `Download` and more. They do no harm.
- **"Set up" formats the card**, with a partition of the wrong type for exFAT. The app mends the type, finds the older photos, keeps everything new away from them, and can put them back. Through a phone's own card slot Android may also erase the space; nothing is left then.
- **"Use as phone storage"** encrypts it. Nothing on it can be repaired.

What it leaves alone: the content of every photo and every file it doesn't know.
