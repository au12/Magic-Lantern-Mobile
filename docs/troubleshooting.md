# When something doesn't work

**The app doesn't see the reader.** Unplug it and plug it in again, without the card. Some phones have USB OTG switched off in their settings (OnePlus, Oppo, Realme, Vivo: search the settings for *OTG*). Some hubs need their own power.

**Nothing happens when the card goes in.** Push it in until it clicks, or pull reader and card out and start again. Readers with several slots work; the app takes the first card it finds.

**Android wants to set up or format the card.** Tap Cancel. Formatting is the one thing that really takes the photos' folders away. If it has happened already, don't take new photos on the card. The check sees that older photos are there and can put them back.

**"The reader has stopped answering".** The app has tried up to seven times by then, with rests, and has taken the reader anew. Unplug it, wait a few seconds, plug it in again. If it stops at the same place each time, try another reader. The log says which command it was, and the report has the last 40.

**Photos are missing after a repair.** Get the newest version of the app and check the card again: 0.2.0 could take a card for one that begins some sectors earlier, and saw no photo on it then. Until they are back, don't take new ones on the card, and don't format it. Without the app, on a Mac: slide the card's lock down, put it in, and paste this into Terminal. The script only reads the card, and copies every photo it can find into a folder on the Mac, with its name if a folder of the camera still knows it.

    curl -fsSLo ~/card.pl https://raw.githubusercontent.com/au12/Magic-Lantern-Mobile/main/tools/mac-rescue.pl && sudo perl ~/card.pl

**It takes very long.** The log says what it is doing. Only the full search and copying photos take minutes. *Stop* is safe.

**"Formatted by Android".** A phone has formatted it as its own storage, scrambled. Only that phone could read what it has written since. Search it for older photos, then format it in the camera.

**The card is fine, but Magic Lantern doesn't start.** Under *Settings*, *It doesn't start*. The app looks for the reason.

**A zip isn't taken.** The app says why. Most often the download was cut short, or it is the source code instead of a build.

**The card is fine, and the camera still doesn't see it.** Under *Settings*, *The camera doesn't see the card*:

1. Camera off, battery out for ten seconds.
2. Clean the contacts with a dry cloth.
3. The little switch on the left side of an SD card has to be up.
4. Turn off the *Boot flag* and try again. If the camera sees the card now, Magic Lantern is what stops.
5. Try another card.

**The camera hangs at the start.** Battery out, card out. Turn off the *Boot flag*, or let the app repair its files.

**"The card doesn't keep what is written to it."** It is worn out, or a fake with less room than it says. Copy your photos and don't use it any more.

**You are looking for a mistake in a module.** *Logs and files* has all that was written down, and saves it as one zip.

**Something else.** Under *Settings*, *Send a report*, and put it into an [issue](https://github.com/au12/Magic-Lantern-Mobile/issues).
