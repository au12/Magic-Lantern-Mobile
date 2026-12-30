package com.au12.mlm.core

/** A page of the knowledge base. [text]: paragraphs; one that begins with "- " is a point in a list, "1. " a step, "! " a warning, "# " a heading. [see]: other pages. */
class Topic(val id: String, val shelf: String, val title: String, val line: String, val text: List<String>, val see: List<String> = emptyList())
/** What a module does. [group]: where it belongs. [care]: what to know before switching it on. */
class ModuleInfo(val file: String, val name: String, val line: String, val more: String, val group: String, val care: String? = null)

/** What a beginner wants to know about Magic Lantern. Written for this app, and in it, so that it works without a network. */
object Learn {
    fun topic(id: String) = topics.firstOrNull { it.id == id }
    fun module(file: String) = modules.firstOrNull { it.file.equals(file, true) }
    /** Found by a search and from the module's page, but not up front: only some cameras have it. */
    val aside = setOf("film", "films", "risk")
    val shelves get() = topics.map { it.shelf }.distinct()
    fun search(text: String): Pair<List<Topic>, List<ModuleInfo>> {
        val w = text.lowercase().split(' ').filter { it.isNotEmpty() }
        fun rank(title: String, rest: String) = if (w.all { it in title.lowercase() }) 0 else if (w.all { it in (title + " " + rest).lowercase() }) 1 else 9
        return topics.map { it to rank(it.title, it.line + " " + it.text.joinToString(" ")) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first } to
            modules.map { it to rank(it.name + " " + it.file, it.line + " " + it.more) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first }
    }

    private const val BASIC = "Start here"; private const val USE = "In the camera"; private const val MAKE = "What you can do with it"; private const val HELP = "When something is wrong"

    val topics = listOf(
        Topic("what", BASIC, "What Magic Lantern is", "Extra features for Canon cameras, started from the card", listOf(
            "Magic Lantern is a free program that volunteers have written for Canon EOS cameras. It adds what Canon left out: focus peaking, zebras, a live histogram, an intervalometer, raw video and much more.",
            "It doesn't replace Canon's firmware. Canon's own software stays in the camera and does the work it always did. Magic Lantern starts from the memory card, runs beside it, and draws a menu of its own.",
            "# What that means for you",
            "- With this card in the camera, you have Magic Lantern.",
            "- With any other card, the camera is as Canon made it.",
            "- Photos stay the same files as before, unless you switch on something like Dual ISO.",
            "Which features there are depends on the camera. Newer ones have fewer.",
            "Magic Lantern is made by its own team. This app isn't part of that team, and neither is Canon."), listOf("risk", "start", "first")),
        Topic("risk", BASIC, "Is it safe?", "What could go wrong, honestly", listOf(
            "Many thousands of people have used it since 2009, and broken cameras are very rare. But it is not from Canon, and nobody gives a warranty for it.",
            "# What helps",
            "- Use the build that is made for your camera and its firmware. This app compares both.",
            "- Charge the battery fully before the first installation.",
            "- When you switch the camera off, wait until the card light has gone out before you open the card door.",
            "- Try it at home first, not on the day of a wedding.",
            "If the camera freezes, take the battery out for a few seconds. That ends almost every freeze.",
            "! Canon doesn't support it. If you send the camera in for repair, send it without this card."), listOf("start", "freeze")),
        Topic("start", BASIC, "How it starts", "A bootable card, and the camera's boot flag", listOf(
            "Three things have to come together before a camera starts Magic Lantern:",
            "1. The camera's boot flag, a small setting inside it. It tells the camera to look at the card when it is switched on. It is turned on once for each camera, by Magic Lantern's installer or by a small script, and stays on.",
            "2. A bootable card: a few letters at its beginning say “start from me”. This app writes them.",
            "3. The file autoexec.bin in the card's main folder. That is Magic Lantern itself. Its fonts, modules and settings are in the folder ML beside it.",
            "If one of the first two is missing, the camera simply starts as always.",
            "! The other way round it can hang: if the boot flag is on, a bootable card without autoexec.bin stops the camera at its start. Take the card out then, and the battery for a moment. This app removes both together."), listOf("nostart", "firmware")),
        Topic("firmware", BASIC, "Why the firmware has to match", "Each build fits one version of Canon's software", listOf(
            "Magic Lantern works hand in hand with Canon's software in the camera. It has to know exactly where each part of that software is, and with every version Canon moves things around.",
            "So a build is made for one camera and one firmware version, and says both in its name. A name that ends in .116 means firmware 1.1.6. With another version it doesn't start.",
            "# Where to see yours",
            "Open the camera's MENU and look for Firmware ver. in the yellow tabs. On most cameras it only shows with the mode dial on P, Tv, Av or M.",
            "If yours is older, update it with Canon's own file for that version. If yours is newer, some cameras can go back and some can't. Look for your camera on Magic Lantern's forum before you try."), listOf("builds", "start")),
        Topic("builds", BASIC, "Builds, nightlies and setups", "What the words on the Builds page mean", listOf(
            "- A build is Magic Lantern, ready for one camera, in a zip.",
            "- A nightly is a build that a computer makes from the newest source code. Despite the name, for most cameras it is the one to take.",
            "- An experimental build tries something new, often for raw video. It may be less stable.",
            "- A setup is this app's own word: a build with your choice of modules, settings and files. The app saves one by itself before it changes a card, and you can keep as many as you like and share them.",
            "The app has no build inside. It keeps every one that you get. If a new one gives trouble, go back to the one from before."), listOf("firmware", "modules")),

        Topic("first", USE, "Your first five minutes", "Open the menu and try something harmless", listOf(
            "1. Put the card in and switch the camera on. The start may take a second longer than before.",
            "2. Press the trash button. Magic Lantern's menu opens. Press it again to close it. On a camera without that button, tap the screen with two fingers.",
            "3. Go through the tabs with the wheel or with left and right, and through a tab with up and down.",
            "4. Go to Overlay and switch on Focus Peak with SET.",
            "5. Close the menu and go to Live View. What is sharp gets colored dots.",
            "Focus Peak only changes what you see, not the photo. And if you get lost: take the card out, and the camera is Canon's again."), listOf("menu", "peaking", "zebras")),
        Topic("menu", USE, "Finding your way in the menu", "The same few buttons everywhere", listOf(
            "- Trash opens and closes it.",
            "- SET switches something on or off, or changes it.",
            "- Q, or on cameras without it another button or a long press of SET, opens more options for the line you are on. A small sign at the edge shows that there are some.",
            "- INFO or DISP shows the help for that line.",
            "# The tabs",
            "Which ones there are depends on the camera and the build. Often: Audio, Expo, Overlay, Movie, Shoot, Focus, Display, Prefs, Modules, Debug and Help.",
            "Your choices are saved when you switch the camera off. After a crash or with the battery pulled out, the last ones may be lost."), listOf("first", "settings")),
        Topic("modules", USE, "Modules", "Parts that you switch on when you need them", listOf(
            "Many features aren't built in but come as modules: small files with the ending .mo in ML/modules. Only what you switch on is loaded, which saves the camera's memory.",
            "# Switching one on",
            "In the camera: Modules tab, SET, then switch the camera off and on. Modules are only loaded at the start.",
            "In this app: Modules, and the switch beside it. The camera finds it switched on at its next start.",
            "# Good habits",
            "- Switch on what you use, not everything. Too many can fill the memory.",
            "- Use the modules that came with the build. One from another build may ask for things that yours doesn't have. The app marks those.",
            "- After a crash, switch off the one you switched on last."), listOf("nostart", "builds")),
        Topic("settings", USE, "Settings and presets", "Where they are kept, and how to start fresh", listOf(
            "Magic Lantern keeps its settings on the card, in ML/SETTINGS. A new card starts with the defaults.",
            "This app can save them on the phone and put them on another card of the same camera. A setup can carry them, too.",
            "To start fresh, go to the Prefs tab in the camera and look for the entry that restores the defaults, or take Magic Lantern off the card here, settings included, and put it back."), listOf("menu")),
        Topic("format", USE, "Formatting the card", "Magic Lantern can survive it", listOf(
            "When you format a card in the camera while Magic Lantern runs, most builds offer to keep it: the camera formats, and Magic Lantern writes itself back.",
            "Formatted in another camera or on a computer, the card is empty, and Magic Lantern is gone with everything else. Put it back with this app.",
            "! If a phone offers to “set up” or format the card, say no. It would wipe your photos."), listOf("start")),
        Topic("without", USE, "Starting without it once", "For when you want just the Canon", listOf(
            "- The surest way: use a card without Magic Lantern.",
            "- On many cameras you can hold SET while you switch the camera on, and Magic Lantern isn't loaded that time.",
            "- To leave it for good, remove it from the card in this app. The camera's boot flag may stay on. It does no harm: from a card that isn't bootable, the camera starts as always."), listOf("start")),

        Topic("peaking", MAKE, "Sharp by hand: focus peaking", "Colored dots on what is in focus", listOf(
            "Autofocus doesn't work with every old or adapted lens. Focus Peak marks the sharpest edges in Live View, so you see where the focus is while you turn the ring.",
            "Overlay tab, Focus Peak. With Q you choose the color and how much is marked.",
            "On many cameras, Magic Zoom in the same tab enlarges a small part of the picture while the rest stays visible."), listOf("first", "zebras")),
        Topic("zebras", MAKE, "The right exposure: zebras and histogram", "See what is too bright before you press the button", listOf(
            "Zebras put stripes on parts that are too bright or too dark. The histogram shows how the brightness is spread, from black on the left to white on the right.",
            "Magic Lantern can work from the raw data of the sensor, where Canon's histogram uses the finished JPEG. If you shoot raw, choose the raw one, if your camera has it: it shows how much room there really is.",
            "Overlay tab, Zebras and Histogram."), listOf("ettr")),
        Topic("ettr", MAKE, "Expose to the right", "As much light as the sensor can take", listOf(
            "The more light reaches the sensor, the less noise. So people who shoot raw expose as brightly as they can without losing the highlights, and darken the photo later. On the histogram, everything moves to the right.",
            "The module Auto ETTR (ettr) finds this exposure for you: one press in Live View, or automatically after each photo in a time lapse."), listOf("zebras", "timelapse")),
        Topic("timelapse", MAKE, "Time lapse", "Photos at intervals, by themselves", listOf(
            "1. Put the camera on a tripod and focus by hand.",
            "2. Shoot tab, Intervalometer. With Q you set the time between two photos.",
            "3. Close the menu. It begins after a few seconds. Turning the mode dial or opening the menu stops it.",
            "For a sunset, where the light changes, look at Auto ETTR, Deflicker and the advanced intervalometer among the modules."), listOf("ettr", "modules")),
        Topic("dualiso", MAKE, "More range: Dual ISO", "Two ISO values in one photo", listOf(
            "Only on some cameras. The build's page says which.",
            "Half of the sensor's lines are read at a low ISO, the other half at a high one. The low one keeps the highlights, the high one lifts the shadows out of the noise.",
            "The raw file looks striped until a program on a computer has put it together, for example MLV App or cr2hdr. The resolution is a little lower in the brightest and darkest parts.",
            "It is worth it for still scenes with strong contrast, and not for everyday photos."), listOf("modules")),
        Topic("rawvideo", MAKE, "Raw video", "What made Magic Lantern famous", listOf(
            "Only on some cameras. The build's page says which.",
            "Canon's movies are compressed. The module mlv_lite records the raw data of each frame instead, with all the room for color and exposure that a raw photo has.",
            "# What it takes",
            "- A fast card. How large a picture is possible depends on the card and on the camera's connection to it. The module Benchmarks measures both.",
            "- Much space: often several gigabytes a minute.",
            "- A program such as MLV App on a computer, which turns the .MLV files into video.",
            "Longer clips go on in files that end in .M00, .M01 and so on. They belong together: this app copies them together."), listOf("modules", "dualiso")),
        Topic("bulb", MAKE, "Long exposures and bulb", "Minutes, without holding a button", listOf(
            "Shoot tab, Bulb Timer: set the time, set the camera to bulb (B on the dial, or in M the time after 30 seconds), and hold the shutter button half pressed for a moment. The camera does the rest. Not every camera has it.",
            "In Live View, exposure simulation can show the result beforehand, up to a limit."), listOf("timelapse")),
        Topic("film", MAKE, "Filmback", "Shoot raw, develop rolls of film in the camera", listOf(
            "Filmback is an optional module for some cameras: you choose a film, shoot a roll in raw, and the camera develops the prints itself, with the colors and the grain of that film.",
            "If your camera can have it, it is in the list of modules, under Optional. It opens with the trash button, in place of Magic Lantern's menu. For cameras without a Magic Lantern of their own there is a Filmback that starts by itself.",
            "The raws stay on the card untouched. Filmback is made by the same person as this app, and is still a test version."), listOf("films", "what")),
        Topic("films", MAKE, "Films and the film creator", "Which films the camera offers, and how to make one", listOf(
            "A film is a small text file on the card, in FILMBACK/FILMS. It says how the film sees colors, how it draws light and dark, and how its grain and its cartridge look.",
            "# The films on a card",
            "Films shows them in the camera's order. Drag them, take some off, add others, then tap Put this on the card. A film of your own that you take off stays on this phone.",
            "# Making one",
            "1. Open the film creator, choose a film to begin with, and tap Make.",
            "2. Turn the knobs, and look at your own photo while you do. Raws of the camera work best, and JPEGs work, too.",
            "3. Give it a name and tap Save film. It is on this phone from then on.",
            "4. Tap Put it on the card. It comes first in the camera's list.",
            "The creator also develops photos: choose a film and photos under Develop, and the prints go to the phone's gallery. It has the camera's own program in it, so a print of a raw looks as it does from the camera.",
            "It is the same page as the Film Lab on the web, out of this app. Nothing is sent anywhere. A link that you share has the whole film in it."), listOf("film")),

        Topic("nostart", HELP, "It doesn't start", "The usual reasons, in the order to check them", listOf(
            "Let the app look first: “It doesn't start” at the top of Help. It checks everything that a card can say.",
            "1. Is it the right card? With two slots, it has to be in the one that the camera starts from. Try the other one, with only this card in the camera.",
            "2. Does the camera have the firmware that the build is made for?",
            "3. Has the first installation been done in this camera? Without its boot flag, no card starts.",
            "4. Is the card bootable? Formatting ends that, unless Magic Lantern was kept.",
            "5. Does it start with all modules off? Then one of them is the reason. Under Modules, the app finds out which in a few starts."), listOf("start", "firmware", "freeze")),
        Topic("freeze", HELP, "The camera hangs or shows an error", "What to do first", listOf(
            "1. Wait ten seconds, for the card light to go out. If the camera gets hot, take the battery out at once.",
            "2. Switch it off. If that does nothing, take the battery out, wait a few seconds, and put it back.",
            "3. If it hangs again at once, take the card out. Without the card, the camera is as Canon made it.",
            "4. In this app, switch all modules off, and try the card again.",
            "After a crash, Magic Lantern often leaves a file such as CRASH00.LOG on the card. The app shows it, and people on Magic Lantern's forum can read much from it.",
            "If it only goes wrong with modules on, let the app find out which one: Modules, Find the bad module. It halves them with each start, so 16 modules take about six starts.",
            "! A camera that hangs even without a card and with a full battery has another problem."), listOf("nostart", "logs", "modules")),
        Topic("logs", HELP, "Logs, and what they are for", "What Magic Lantern and its modules write down", listOf(
            "A log is a text file in which a program notes what it did, and when. Whoever looks for a mistake wants to see it.",
            "Most are in the folder ML/LOGS. A module can write one anywhere on the card, and the app finds it by what is in it, not only by its name.",
            "# Finding a mistake in a module",
            "1. Do in the camera what goes wrong, then switch it off and wait for the card light to go out.",
            "2. Put the card in the reader and tap Logs and files. On the card's page, it is under More.",
            "3. Tap Save all logs. The zip has every log, the settings, and a list of the modules with their check numbers, so that nobody has to ask which version it was.",
            "4. Next time, what has come since then is marked as new.",
            "# A good start beside a bad one",
            "When everything works, tap Compare two sets of logs and keep the logs. After a bad start, compare the card with them. The app shows only what differs: lines, settings, and modules. Times and memory addresses are others at every start, so they don't count unless you want them to.",
            "Lines with words like “error” or “assert” stand out in color. That is a hint, not a verdict.",
            "! The times are from the camera's clock. If that is wrong, so are they."), listOf("freeze", "ask")),
        Topic("cardtest", HELP, "Testing a card", "What a test can tell, and what it can't", listOf(
            "Cards wear out, and some were never what the label says. A test reads the card and never writes to it, so your photos are safe.",
            "- Places that can't be read are the first sign of a card that is failing. The app says which files lie there. Copy your photos and stop using it.",
            "- A counterfeit card says that it is larger than it is. Everything works until it is full, and then new photos overwrite old ones. The app looks if the beginning of the card shows up a second time further back. There may be counterfeits that do it another way.",
            "- The speed is that of reading, through this reader and this phone. A slow reader makes a fast card look slow.",
            "# Fast enough for raw video?",
            "The camera has to write as fast as the video comes in. How much that is depends on the size of the picture: 1280 × 720 at 24 frames a second with 14 bits is about 39 MB in each second, 1920 × 1080 about 87. Cards write slower than they read, and some cameras are slower than the card.",
            "The real number comes from the camera itself, with the module Benchmarks. The app doesn't measure writing, because it would have to write to your card for that."), listOf("rawvideo", "freeze")),
        Topic("err70", HELP, "Err 70 and “memory”", "When the camera runs out of room", listOf(
            "Canon's software and Magic Lantern share the camera's memory. When too many modules are loaded, there may be too little left, and the camera shows Err 70 or another error, often in long bursts.",
            "Take the battery out for a moment, then switch off modules that you don't use. Games and tests go first."), listOf("modules", "freeze")),
        Topic("ask", HELP, "Where to ask", "The people who know", listOf(
            "Magic Lantern's forum at magiclantern.fm has a section for each camera. Before you ask, note three things: the camera, its firmware, and the name of the build. The app shows all three under Magic Lantern on the first page.",
            "If the trouble is with this app, or a card that it repaired, use the report under Settings. It goes to this app's maker, and not to the Magic Lantern team."), listOf("nostart")),
    )

    private const val PHOTO = "Photos"; private const val VIDEO = "Video"; private const val TOOL = "Tools"; private const val FUN = "Games and tests"

    val modules = listOf(
        ModuleInfo("adv_int", "Advanced intervalometer", "Time lapses whose settings change on the way", "You set the exposure and the interval for some points in time, and it moves smoothly from one to the next.", PHOTO),
        ModuleInfo("autoexpo", "Auto exposure", "An exposure program with curves of your own", "Chooses ISO, aperture and shutter time from the brightness, by curves that you set.", PHOTO),
        ModuleInfo("bramp", "Bulb ramping", "Time lapses from day to night", "Changes the exposure little by little while the light changes.", PHOTO),
        ModuleInfo("deflick", "Deflicker", "Evens out the brightness of a series", "Writes the correction beside each raw in a small file that Lightroom and similar programs read. The raws aren't changed.", PHOTO),
        ModuleInfo("dual_iso", "Dual ISO", "Two ISO values in one photo", "More range from dark to bright. The raws need a program such as MLV App or cr2hdr on a computer.", PHOTO, "Switch it off again after use: photos taken with it look striped until they are converted."),
        ModuleInfo("ettr", "Auto ETTR", "As bright as possible without losing highlights", "Finds the exposure to the right for one photo or a whole time lapse.", PHOTO),
        ModuleInfo("silent", "Silent pictures", "Photos without the shutter", "Takes raw pictures from Live View, without a sound and without wear. Good for time lapses.", PHOTO, "Moving things can look bent, because the picture is read line by line."),
        ModuleInfo("filmback", "Filmback", "Film rolls, developed in the camera", "Choose a film, shoot a roll in raw, and the camera makes the prints.", PHOTO, "Needs memory. If the camera shows a message about memory, switch other modules off."),
        ModuleInfo("mlv_lite", "Raw video", "Records raw video, light on memory", "The one to begin with. Without sound of its own; add mlv_snd for that.", VIDEO, "Needs a fast card and much space."),
        ModuleInfo("mlv_rec", "Raw video, the older way", "Raw video with more extras", "Older than mlv_lite, and a little slower. Use one of the two, not both.", VIDEO, "Needs a fast card and much space."),
        ModuleInfo("raw_rec", "Raw video, the first one", "Records to the old .RAW files", "Only in old builds. mlv_lite has taken its place.", VIDEO),
        ModuleInfo("mlv_play", "Raw video player", "Plays raw video in the camera", "To see what you have, not in full quality.", VIDEO),
        ModuleInfo("mlv_snd", "Sound for raw video", "Records sound with raw video", "Works together with mlv_lite or mlv_rec.", VIDEO),
        ModuleInfo("crop_rec", "Crop video", "Records only the middle of the sensor", "More detail and a longer reach for raw video, on some cameras.", VIDEO, "Still a trial on most cameras."),
        ModuleInfo("dot_tune", "Dot tune", "Fine-tunes the autofocus for a lens", "Finds the value for the camera's AF microadjustment without test charts. Only for cameras that have that setting.", TOOL),
        ModuleInfo("file_man", "File manager", "Looks through the card in the camera", "Shows, copies and deletes files on the card.", TOOL, "What it deletes is gone."),
        ModuleInfo("pic_view", "Picture viewer", "Shows pictures from the file manager", "Other modules use it to show a picture.", TOOL),
        ModuleInfo("img_name", "File names", "Changes the letters in IMG_1234", "Gives photos a beginning of your own, for example to tell two cameras apart.", TOOL),
        ModuleInfo("lua", "Lua scripts", "Runs small programs from the card", "The scripts are in ML/scripts. A setup can carry your own.", TOOL),
        ModuleInfo("bench", "Benchmarks", "Measures the card and the memory", "Shows if a card is fast enough for raw video.", TOOL),
        ModuleInfo("edmac", "EDMAC tools", "For developers", "Shows how the camera moves data around. Nobody else needs it.", FUN),
        ModuleInfo("selftest", "Self tests", "For developers", "Tries many functions of the camera, one after the other.", FUN, "Some tests take shutter releases or can freeze the camera."),
        ModuleInfo("arkanoid", "Arkanoid", "A game with bricks", "For waiting at an airport.", FUN),
        ModuleInfo("doom", "Doom", "The game from 1993", "Needs a file with its levels, such as doom1.wad, which isn't included.", FUN),
    )
}
