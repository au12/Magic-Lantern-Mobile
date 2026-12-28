# How it repairs

It knows FAT32 and exFAT, which cameras use for cards up to 32 GB and above. Everything below is first done in the phone's memory. The card is written once, at the end.

| Trouble | What it does |
|---|---|
| The partition table is gone or wrong | Finds the file system and writes the entry again |
| The first sectors are damaged | Brings them back from the copy that the card keeps |
| The check number over the first sectors is wrong. Magic Lantern's mark is inside it, so a tool that sets the mark carelessly makes a card that no camera takes | Works it out again |
| The card was pulled out while in use | Marks it as put away |
| The two lists of what lies where disagree (FAT32) | Takes the better one, sector by sector |
| A file's chain is broken, too long, or runs into another one's | Measures what the file must be, and cuts or parts them. Photos win over anything else |
| Folders have damaged entries | Drops what is nonsense, keeps what makes sense |
| Photos are on the card, but in no folder | Reads the unused part for them and puts them back into `DCIM`, whole |
| A phone has left folders of its own, empty ones | Takes them away. `Android` folders with files in them stay |
| A phone has moved photos to `LOST.DIR` | Moves them back into `DCIM`, with a name that the camera reads |
| Magic Lantern's or Filmback's files are missing, damaged or of another version | Writes them again. Settings, films of your own, prints and your choice of modules stay |
| Something from an earlier start keeps modules from loading | Takes it away |
| The mark is missing | Sets it, in both copies on exFAT |

It takes a file for a photo only if its inner structure is whole: every box of a CR3, every segment of a JPEG.

What it leaves alone: the content of every photo and every file it doesn't know.
