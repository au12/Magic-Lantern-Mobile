package com.au12.mlm.core

enum class Medium { SD, CF, BOTH }

/**
 * A camera that Magic Lantern runs on, or may one day. [firmware]: the versions of Canon's that it is made for; with
 * any other it doesn't start. [tag]: what Magic Lantern calls it. [exif]: what it writes into its photos, by region.
 */
class CameraModel(val id: String, val name: String, val firmware: List<String>, val medium: Medium, val exif: List<String>, val stage: Stage = Stage.WORKS, val also: String = "") {
    /** [GITHUB]: its build is a release on GitHub. [WORKS]: Magic Lantern's team has builds for it. [EARLY]: somebody is working on it, bring your own zip. */
    enum class Stage { GITHUB, WORKS, EARLY }
    /** It reads FAT32 only, whatever the size of the card. */
    val small get() = id in setOf("5D", "5D2", "50D", "500D")
    /** Not every one of them reads exFAT, as far as the app knows. */
    val unsure get() = id == "7D"
    /** Its boot flag is turned on by Magic Lantern's installer, which the firmware menu runs. Newer ones have no such menu entry for it, or nobody has said how. */
    val installs get() = id !in setOf("R", "RP", "M50", "850D", "other")
    /** The team's own page for it. */
    val page get() = if (stage == Stage.WORKS) "https://builds.magiclantern.fm/$id.html" else null
}

/**
 * The versions come from magiclantern.fm's pages for the 6D and 200D, and for the others from two lists that agree:
 * fotollection.org (checked by them on 2026-12-05) and M-Film's. The card types are Canon's.
 */
object Cameras {
    private fun c(id: String, name: String, fw: String, m: Medium, vararg exif: String, stage: CameraModel.Stage = CameraModel.Stage.WORKS, also: String = "") =
        CameraModel(id, name, fw.split(' ').filter { it.isNotEmpty() }, m, exif.map { "Canon EOS $it" }, stage, also)
    private val EARLY = CameraModel.Stage.EARLY; private val IN = CameraModel.Stage.GITHUB

    val all = listOf(
        c("R", "EOS R", "1.8.0", Medium.SD, "R", "Ra", stage = IN),
        c("5D", "EOS 5D (2005)", "1.1.1", Medium.CF, "5D", stage = IN, also = "Classic Mark I"),
        c("5D2", "EOS 5D Mark II", "2.1.2", Medium.CF, "5D Mark II", also = "5D2"),
        c("5D3", "EOS 5D Mark III", "1.1.3 1.2.3", Medium.BOTH, "5D Mark III", also = "5D3"),
        c("6D", "EOS 6D", "1.1.6", Medium.SD, "6D"),
        c("6D2", "EOS 6D Mark II", "1.1.1", Medium.SD, "6D Mark II", also = "6D2"),
        c("7D", "EOS 7D", "2.0.3", Medium.CF, "7D"),
        c("7D2", "EOS 7D Mark II", "1.1.2", Medium.BOTH, "7D Mark II", also = "7D2"),
        c("50D", "EOS 50D", "1.0.9", Medium.CF, "50D"),
        c("60D", "EOS 60D", "1.1.1", Medium.SD, "60D"),
        c("70D", "EOS 70D", "1.1.2", Medium.SD, "70D"),
        c("100D", "EOS 100D", "1.0.1", Medium.SD, "100D", "REBEL SL1", "Kiss X7", also = "Rebel SL1, Kiss X7"),
        c("200D", "EOS 200D", "1.0.1", Medium.SD, "200D", "Rebel SL2", "Kiss X9", also = "Rebel SL2, Kiss X9"),
        c("500D", "EOS 500D", "1.1.1", Medium.SD, "500D", "REBEL T1i", "Kiss X3", also = "Rebel T1i, Kiss X3"),
        c("550D", "EOS 550D", "1.0.9", Medium.SD, "550D", "REBEL T2i", "Kiss X4", also = "Rebel T2i, Kiss X4"),
        c("600D", "EOS 600D", "1.0.2", Medium.SD, "600D", "REBEL T3i", "Kiss X5", also = "Rebel T3i, Kiss X5"),
        c("650D", "EOS 650D", "1.0.4", Medium.SD, "650D", "REBEL T4i", "Kiss X6i", also = "Rebel T4i, Kiss X6i"),
        c("700D", "EOS 700D", "1.1.5", Medium.SD, "700D", "REBEL T5i", "Kiss X7i", also = "Rebel T5i, Kiss X7i"),
        c("750D", "EOS 750D", "1.1.0", Medium.SD, "750D", "Rebel T6i", "Kiss X8i", also = "Rebel T6i, Kiss X8i"),
        c("1100D", "EOS 1100D", "1.0.5", Medium.SD, "1100D", "REBEL T3", "Kiss X50", also = "Rebel T3, Kiss X50"),
        c("EOSM", "EOS M", "2.0.2", Medium.SD, "M"),
        c("5D4", "EOS 5D Mark IV", "1.3.3", Medium.BOTH, "5D Mark IV", stage = EARLY, also = "5D4"),
        c("77D", "EOS 77D", "1.1.0", Medium.SD, "77D", "9000D", stage = EARLY, also = "9000D"),
        c("80D", "EOS 80D", "1.0.3", Medium.SD, "80D", stage = EARLY),
        c("850D", "EOS 850D", "1.0.0", Medium.SD, "850D", "Rebel T8i", "Kiss X10i", stage = EARLY, also = "Rebel T8i, Kiss X10i"),
        c("1200D", "EOS 1200D", "1.0.2", Medium.SD, "1200D", "REBEL T5", "Kiss X70", stage = EARLY, also = "Rebel T5, Kiss X70"),
        c("1300D", "EOS 1300D", "1.1.0", Medium.SD, "1300D", "Rebel T6", "Kiss X80", stage = EARLY, also = "Rebel T6, Kiss X80"),
        c("EOSM2", "EOS M2", "1.0.3", Medium.SD, "M2", stage = EARLY),
        c("M50", "EOS M50", "1.1.0", Medium.SD, "M50", "Kiss M", stage = EARLY, also = "Kiss M"),
        c("RP", "EOS RP", "1.6.0", Medium.SD, "RP", stage = EARLY),
    )

    /** A camera that isn't on the list: whoever has a build for it can use the app all the same. */
    val OTHER = CameraModel("other", "Other camera", emptyList(), Medium.BOTH, emptyList(), EARLY)
    /** What the practice card is from. */
    val PRACTICE = CameraModel("practice", "Practice camera", listOf("1.8.0"), Medium.SD, listOf("Canon practice camera"), IN)

    /** For a list to choose from: by number, as people look for them. */
    val sorted by lazy { all.sortedWith(compareBy({ c -> c.name.removePrefix("EOS ").takeWhile { it.isDigit() }.toIntOrNull() ?: 9999 }, { it.name })) }

    fun byId(id: String?) = (all + OTHER + PRACTICE).firstOrNull { it.id.equals(id, true) }
    fun byExif(model: String?) = model?.trim()?.let { m -> (all + PRACTICE).firstOrNull { c -> c.exif.any { it.equals(m, true) } } }

    /** The camera and the version in names such as magiclantern.2025-06-20.6D.116.zip, mfilm-eosm-202-0.2.zip or 5D3_113.sym. */
    fun byName(name: String): Pair<CameraModel, String>? {
        val words = name.substringAfterLast('/').split('.', '-', '_', ' ').filter { it.isNotEmpty() }
        for (c in all) for (f in c.firmware) {
            val d = f.filter { it.isDigit() }
            val ids = listOf(c.id) + if (c.id == "M50" || c.id == "RP") emptyList() else listOf("EOS${c.id}")
            for (id in ids) {
                if (words.any { it.equals(id + d, true) }) return c to f
                for (k in 0 until words.size - 1) if (words[k].equals(id, true) && words[k + 1] == d) return c to f
            }
        }
        return null
    }

    fun search(text: String): List<CameraModel> {
        val t = text.filter { it.isLetterOrDigit() }
        fun String.bare() = filter { it.isLetterOrDigit() }
        if (t.isEmpty()) return sorted
        // "eos r" is in every "EOS Rebel", too: the camera of just that name comes first
        return sorted.filter { c -> (listOf(c.name, c.id) + c.also.split(',') + c.exif).any { it.bare().contains(t, true) } }
            .sortedBy { c -> val n = c.name.bare(); if (n.equals(t, true) || c.id.equals(t, true)) 0 else if (n.startsWith(t, true)) 1 else 2 }
    }
}
