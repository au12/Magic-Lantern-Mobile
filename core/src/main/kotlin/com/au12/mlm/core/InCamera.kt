package com.au12.mlm.core

/** One thing to do with the camera in one's hands. [wait]: how long is normal. [other]: what to do if it goes differently. */
class CameraStep(val title: String, val text: String, val wait: String? = null, val other: String? = null)

/**
 * What only a person can do, in the camera, step by step. No picture of a menu and no quoted line that isn't known to be
 * there: cameras differ, and whoever looks for a word that doesn't exist gets stuck.
 */
object InCamera {
    enum class Part(val title: String) {
        /** Canon's version in the camera. */
        FIRMWARE("Look up the firmware"),
        FORMAT("Format the card in the camera"),
        /** With Magic Lantern's installer, once for each camera. */
        FIRST("Start it for the first time"),
        NEXT("Start it from this card"),
        /** The EOS R runs a small script from the card. */
        SCRIPT("Let the camera run the script"),
        OFF("Turn off the camera's boot flag"),
    }

    /** Magic Lantern runs, but it isn't its menu that opens. */
    private fun name(film: Boolean) = if (film) "Filmback" else "Magic Lantern's menu"
    private const val PULL = "Take the battery out for ten seconds, put it back, and do this step again."
    private const val OUT = "Take the card out of the reader and put it into the camera. "

    /** [film]: Filmback comes up in place of the menu. [ran]: Magic Lantern has started in this camera before. */
    fun steps(part: Part, c: CameraModel?, film: Boolean = false): List<CameraStep> = when (part) {
        Part.FIRMWARE -> listOf(
            CameraStep(mode(c), "In the automatic modes, Canon hides the line with the firmware version."),
            CameraStep("Press MENU", "Go through the yellow tabs with the wrench, to the last one."),
            CameraStep("Read the line with the firmware version", when (c?.firmware?.size ?: 0) { 0 -> "It ends in three numbers with points between them."; 1 -> "It has to say ${c!!.firmware[0]}."; else -> "It has to say ${c!!.firmware.joinToString(" or ")}. Both work, each with its own build." } + if (c?.id == "R") " There are two builds of 1.8.0. The app finds out later which one yours is." else "", other = "If it says something else, don't install anything yet. The step before this one says what can be done."))
        Part.FORMAT -> listOf(
            CameraStep("Put the card into the camera", "Switch it on, and take no photos with it before it is formatted. If the camera has two slots, use the one that it starts from, and take the other card out."),
            CameraStep("Press MENU, and choose Format card", "It is in the first yellow tab on most cameras. This erases everything on the card."),
            CameraStep("If Magic Lantern asks whether to keep itself", "Both answers are fine here. The app looks at the card again afterwards.", other = "You only see this if Magic Lantern is running."),
            CameraStep("Switch the camera off", "Wait until the card light is out. Then put the card back into the reader.", "A second or two"))
        Part.FIRST -> when (c?.id) {
            "5D" -> listOf(
                CameraStep("Full battery, no battery grip", "The battery must not run out in the next minute."),
                CameraStep("Card in, mode dial to P", OUT + "Switch the camera on. Until the next step is done it starts as always."),
                CameraStep("Press MENU, go to the firmware line, press SET", "It is in the yellow tabs. Confirm with SET when the camera asks. It speaks of an update, but it only runs Magic Lantern's small installer from the card.", "The screen may go dark. The blue light tells you more",
                    "If the camera finds no update file, or more than one: exactly one file that ends in .fir may be on the card."),
                CameraStep("Watch the blue light", "Steady blue: the boot flag is on. Blinking blue: it is off now. Red: the installer has stopped, and nothing was changed.", "Less than a minute",
                    "Blinking? Take the battery out, put it back, and run the installer once more: it turns the flag on and off by turns. No light after a minute: take the battery out, and ask before you try again."),
                CameraStep("Take the battery out and put it back", "Then switch the camera on with this card in it."),
                CameraStep("Press the trash button", "${name(film)} opens.", other = "If it doesn't, look at “It doesn't start” in this app."))
            "R" -> next(c, film)
            else -> listOf(
                CameraStep("Put the card into the camera", "Take it out of the reader first." + (if (c?.medium == Medium.BOTH) " Leave only this card in the camera." else "")),
                CameraStep("Full battery, no grip, no flash", "${mode(c)}. The battery must not run out in the next two minutes."),
                CameraStep("Press MENU, go to the firmware line, press SET", "It is in the last yellow tab. The camera asks whether to update: that is expected, confirm it. It gets no new firmware. It runs Magic Lantern's installer from the card.", "Up to a minute",
                    "If the camera finds no update, the installer isn't on the card, or the card isn't the one it looks at."),
                CameraStep("Read what the installer says", "It turns on the camera's boot flag, and says when it is done.", "About a minute",
                    "If it offers to turn the boot flag off, the flag was on already. Don't accept. Switch the camera off instead. If the screen stays black for more than a minute, take the battery out for ten seconds, and try to start from this card. Run the installer again only if that fails."),
                CameraStep("Switch the camera off and on again", "It starts Magic Lantern from the card now. A start takes a little longer than before.", "A few seconds"),
                CameraStep(menu(c), "${name(film)} opens. ${closing(c)}", other = "If only Canon's menu or nothing opens, look at “It doesn't start” in this app."))
        }
        Part.NEXT -> next(c, film)
        Part.SCRIPT -> listOf(
            CameraStep("Put the card into the camera", "Switch it on, and wait until it shows its usual screen."),
            CameraStep("Press PLAY", "It doesn't matter if there is no photo on the card."),
            CameraStep("Press SET once", "The camera runs the script now. The screen may show nothing at all.", "A few seconds", "If the camera freezes: $PULL"),
            CameraStep("Switch the camera off", "Wait until the card light is out. Then put the card back into the reader."))
        Part.OFF -> when (c?.id) {
            "R" -> emptyList()
            "5D" -> listOf(
                CameraStep("Magic Lantern's installer on the card", "The same file as the first time, ${OnCard.INSTALLER}. The app can put it there."),
                CameraStep("Run it again, as you did the first time", "Mode dial to P, MENU, the firmware line, SET."),
                CameraStep("Wait for the blinking blue light", "It means that the boot flag is off. Then take the battery out and put it back.", "Less than a minute", "Steady blue means that it is on now. Take the battery out, put it back, and run it once more."))
            else -> listOf(
                CameraStep("Card with Magic Lantern in, full battery", "${mode(c)}."),
                CameraStep("Press MENU, go to the firmware line, press SET", "Confirm. Magic Lantern's installer starts from the card.", "Up to a minute"),
                CameraStep("Follow the installer to turn the boot flag off", "It offers that if the flag is on.", other = "If it doesn't, the page that your build comes from says how."),
                CameraStep("Then take Magic Lantern off the card", "With this app. From then on the camera is as Canon made it."))
        }
    }

    /** The EOS M has no dial with an M on it. */
    private fun mode(c: CameraModel?) = when (c?.id) { "5D" -> "Turn the mode dial to P"; "EOSM", "EOSM2" -> "Set the camera to M"; else -> "Turn the mode dial to M" }
    private fun next(c: CameraModel?, film: Boolean) = listOf(
        CameraStep("Put the card into the camera", "Take it out of the reader first" + (if (c?.medium == Medium.BOTH) ", and leave only this card in the camera" else "") + ". Close the card door, then switch the camera on.", if (c?.id == "R") "The first start takes up to two minutes. Leave the camera alone" else "A few seconds longer than without Magic Lantern",
            "If the screen stays black for more than ${if (c?.id == "R") "three minutes" else "a minute"}, take the battery out for ten seconds. Your photos are safe."),
        CameraStep(menu(c), "${name(film)} opens. ${closing(c)}", other = "If only Canon's menu or nothing opens, look at “It doesn't start” in this app."))
    /** The button is Canon's Erase button. The EOS M has none. */
    private fun menu(c: CameraModel?) = if (c?.id == "EOSM" || c?.id == "EOSM2" || c?.id == "M50") "Tap the screen with two fingers" else "Press the trash button"
    private fun closing(c: CameraModel?) = if (c?.id == "EOSM" || c?.id == "EOSM2" || c?.id == "M50") "Your build's page says if it is another button on yours." else "Leave playback first: there, the button deletes photos."
}

/** The two lines in Canon's own scripting language that an EOS R runs from a card. The app writes them, and takes only these away again. */
object Scripts {
    enum class Job(val line: String) { INFO("CamInfo_Debug(1)"), ON("EnableBootDisk()"), OFF("DisableBootDisk()") }
    private const val REQ = "script.req"; private const val RUN = "extend.m"
    private val req = "for DC_scriptdisk".toByteArray()
    private fun run(j: Job) = "private sub Initialize()\n    ${j.line}\nend sub\n".toByteArray()

    fun put(v: Volume, j: Job) { v.write(REQ, req); v.write(RUN, run(j)); v.find("CAM_INFO.XML")?.let { v.drop(it) }; Flags.write(v, Flags.State.SCRIPT) }
    /** Which of them is on the card. */
    fun on(v: Volume): Job? = v.find(RUN)?.takeIf { !it.dir && it.size < 200 }?.let { n -> val b = v.bytes(n); Job.entries.firstOrNull { run(it).contentEquals(b) } }
    /** Takes them off, and the mark that makes the camera look for them. */
    fun clear(v: Volume) {
        if (on(v) == null) return
        v.drop(v.find(RUN)!!); v.find(REQ)?.takeIf { it.size < 100 && v.bytes(it).contentEquals(req) }?.let { v.drop(it) }
        if (Flags.read(v) == Flags.State.SCRIPT) Flags.write(v, Flags.State.NONE)
    }
}
