package com.au12.mlm.core

/**
 * The words that a Canon camera looks for in a card's first sectors. Where they go: edit_card_flags.py by kitor and
 * others, make_bootable_exfat.py by riz, both from Magic Lantern; and prepare-card.sh of Filmback.
 */
object Flags {
    enum class State { START, SCRIPT, NONE }

    fun read(v: Volume): State {
        val b = v.dev.read(v.start)
        return if (v is ExFat) {
            if (b.text(122, 8) == "BOOTDISK" && b.text(130, 11) == "EOS_DEVELOP") State.START else State.NONE
        } else when {
            b.text(71, 11) == "EOS_DEVELOP" && b.text(92, 8) == "BOOTDISK" -> State.START
            b.text(496, 6) == "SCRIPT" -> State.SCRIPT
            else -> State.NONE
        }
    }

    fun write(v: Volume, to: State) {
        if (v is ExFat) {
            if (to == State.SCRIPT) throw CardError("This needs a card of 32 GB or less, formatted in the camera")
            for (copy in 0..1) {
                val at = v.start + copy * 12
                val b = v.dev.read(at, 12)
                if (to == State.START) { b.putText(122, "BOOTDISK"); b.putText(130, "EOS_DEVELOP") }
                else for (i in 122 until 141) b.p8(i, 0)
                ExFat.putSum(b)
                v.dev.write(at, 12, b)
            }
            return
        }
        val b = v.dev.read(v.start)
        when (to) {
            State.START -> {
                b.putText(71, "EOS_DEVELOP"); b.putText(92, "BOOTDISK")
                if (b.text(496, 6) == "SCRIPT") for (i in 496 until 502) b.p8(i, 0)
            }
            State.SCRIPT -> b.putText(496, "SCRIPT")
            State.NONE -> {
                if (b.text(71, 11) == "EOS_DEVELOP") b.putText(71, "EOS_DIGITAL")
                if (b.text(92, 8) == "BOOTDISK") for (i in 92 until 100) b.p8(i, 0)
                if (b.text(496, 6) == "SCRIPT") for (i in 496 until 502) b.p8(i, 0)
            }
        }
        v.dev.write(v.start, 1, b)
    }
}
