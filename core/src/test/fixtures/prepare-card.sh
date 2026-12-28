#!/bin/sh
# prepare-card.sh - puts Filmback on a memory card for the EOS R, on a Mac or on Linux.
#
#   sh prepare-card.sh /Volumes/EOS_DIGITAL           Filmback, and the Magic Lantern it runs on
#   sh prepare-card.sh ml /Volumes/EOS_DIGITAL        only that Magic Lantern, to try it by itself first
#
# Once for each camera, with a card of 32 GB or less, freshly formatted in the camera:
#
#   sh prepare-card.sh check /Volumes/EOS_DIGITAL     the camera will write down which firmware it has
#   sh prepare-card.sh on    /Volumes/EOS_DIGITAL     the camera will turn its start-up switch on
#   sh prepare-card.sh off   /Volumes/EOS_DIGITAL     the camera will turn its start-up switch off
#
#   sh prepare-card.sh read  /Volumes/EOS_DIGITAL     shows what the camera wrote, copies Filmback's report here
#
# It copies the files, compares them, and changes a few words in the card's first sectors, which
# needs your password. It looks at them before it writes, and reads them back afterwards. "read"
# changes nothing on the card. Photos, rolls and settings on it stay as they are.
#
# GPL-2.0-or-later. Part of Filmback. Where the words go: edit_card_flags.py by kitor and others,
# make_bootable_exfat.py by riz, both from Magic Lantern.

set -u
HERE=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d "${TMPDIR:-/tmp}/filmback.XXXXXX") || exit 1
trap 'rm -rf "$T"' EXIT
trap 'exit 1' INT TERM

die() { echo "Stopped: $1" >&2; exit 1; }
at() { dd if="$1" bs=1 skip="$2" count="$3" 2>/dev/null | LC_ALL=C tr -d '\000'; }
hex() { dd if="$1" bs=1 skip="$2" count="$3" 2>/dev/null | od -An -v -tx1 | tr -d ' \n'; }
size() { wc -c < "$1" | tr -d ' '; }

# put FILE OFFSET WORD
put() { printf '%s' "$3" | dd of="$1" bs=1 seek="$2" conv=notrunc 2>/dev/null; }

# The sum that exFAT keeps of its first eleven sectors, as eight hex digits, lowest byte first
exfat_sum() {
    dd if="$1" bs=512 count=11 2>/dev/null | od -An -v -tu1 | awk '
        { for (i = 1; i <= NF; i++) { if (n != 106 && n != 107 && n != 112) s = (int(s / 2) + (s % 2) * 2147483648 + $i) % 4294967296; n++ } }
        END { for (i = 0; i < 4; i++) { printf "%02x", s % 256; s = int(s / 256) } }'
}

# mark KIND OLD NEW: the card's first 24 sectors with the words in them. KIND: start or script
mark() {
    [ "$(size "$2")" = 12288 ] || die "the card's first sectors could not be read"
    [ "$(hex "$2" 510 2)" = 55aa ] || die "that is not the start of a memory card"
    cp "$2" "$3"
    if [ "$(at "$2" 3 8)" = "EXFAT   " ]; then
        [ "$1" = start ] || die "this needs a card of 32 GB or less, formatted in the camera"
        [ "$(hex "$2" 108 1)" = 09 ] || die "the card has an unusual sector size"
        [ "$(exfat_sum "$2")" = "$(hex "$2" 5632 4)" ] || die "the card's first sectors are damaged. Format it in the camera"
        for i in 0 6144; do put "$3" $((i + 122)) BOOTDISK; put "$3" $((i + 130)) EOS_DEVELOP; done
        # that sum again, 128 times over, in the twelfth sector, and in its copy
        s=$(exfat_sum "$3" | sed 's/\(..\)/\1 /g'); o=
        for b in $s; do o="$o\\0$(printf '%03o' "0x$b")"; done
        i=0; while [ $i -lt 128 ]; do printf '%b' "$o"; i=$((i + 1)); done > "$T/sum"
        for i in 11 23; do dd if="$T/sum" of="$3" bs=512 seek=$i conv=notrunc 2>/dev/null; done
        [ "$(exfat_sum "$3")" = "$(hex "$3" 5632 4)" ] || die "something went wrong while preparing the sectors"
        ALLOWED='(p % 6144 >= 122 && p % 6144 < 141) || (p % 6144 >= 5632)'
    elif [ "$(at "$2" 82 5)" = FAT32 ]; then
        [ "$(hex "$2" 11 2)" = 0002 ] || die "the card has an unusual sector size"
        if [ "$1" = start ]; then put "$3" 71 EOS_DEVELOP; put "$3" 92 BOOTDISK; else put "$3" 496 SCRIPT; fi
        ALLOWED='(p >= 71 && p < 82) || (p >= 92 && p < 100) || (p >= 496 && p < 502)'
    else die "the card is neither FAT32 nor exFAT. Format it in the camera"; fi
    # nothing but those bytes may differ
    n=$(cmp -l "$2" "$3" 2>/dev/null | awk "{ p = \$1 - 1; if (!($ALLOWED)) bad++ } END { print bad + 0 }")
    [ "$(size "$3")" = 12288 ] && [ "$n" = 0 ] || die "something went wrong while preparing the sectors"
}

# for the tests: only the sectors, in a file
if [ "${1:-}" = --sectors ]; then mark "$2" "$3" "$4"; exit 0; fi

usage() { sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
ALONE=0
case ${1:-} in
check|on|off|read) [ $# = 2 ] || usage; WHAT=$1; CARD=${2%/} ;;
ml) [ $# = 2 ] || usage; WHAT=start; ALONE=1; CARD=${2%/} ;;
"" | -*) usage ;;
*) [ $# = 1 ] || usage; WHAT=start; CARD=${1%/} ;;
esac
[ -d "$CARD" ] || die "there is no card at $CARD"

if [ "$WHAT" = read ]; then
    found=0
    if [ -f "$CARD/CAM_INFO.XML" ]; then
        found=1
        if grep -q '7\.3\.9' "$CARD/CAM_INFO.XML"; then echo "Firmware 1.8.0, build 7.3.9: the right one."
        elif grep -q '7\.4\.0' "$CARD/CAM_INFO.XML"; then echo "Firmware 1.8.0, but build 7.4.0. Filmback needs the older build, 7.3.9."
        else echo "Not the firmware that Filmback needs. The camera says:"; grep -i -A4 '<FirmwareVer' "$CARD/CAM_INFO.XML"; fi
    fi
    if [ -f "$CARD/FILMBACK/REPORT.TXT" ]; then
        found=1
        OUT=$HOME/Desktop; [ -d "$OUT" ] || OUT=$HOME
        OUT=$OUT/filmback-report-$(date +%Y-%m-%d-%H%M%S).txt
        cp "$CARD/FILMBACK/REPORT.TXT" "$OUT" || die "the report could not be copied"
        sed -n '/^SUMMARY/,/^ROLLS/p' "$OUT" | sed '$d' | tr -d '\r'
        echo "The whole report: $OUT"
    fi
    for f in "$CARD"/CRASH*.LOG "$CARD"/crash*.log; do [ -f "$f" ] && { found=1; echo "The camera crashed once and wrote $f"; }; done
    [ $found = 1 ] || die "the camera has not written anything on this card yet"
    exit 0
fi

DEV=$(df -P "$CARD" | awk 'NR == 2 { print $1 }')
WHERE=$(df -P "$CARD" | awk 'NR == 2 { $1 = $2 = $3 = $4 = $5 = ""; sub(/^ +/, ""); print }')
[ "$WHERE" = "$CARD" ] || die "$CARD is a folder, not a card"
case $(uname -s) in
Darwin)
    INFO=$(diskutil info "$DEV") || die "that is not a disk"
    echo "$INFO" | grep -Eqi 'FAT32|ExFAT' || die "that is not a card that the camera has formatted"
    echo "$INFO" | grep -Eq 'Device Location: *External|Removable Media: *(Removable|Yes)|Internal: *No' || die "that disk is inside your Mac"
    RAW=$(echo "$DEV" | sed 's|/dev/disk|/dev/rdisk|')
    ;;
Linux)
    case $(df -PT "$CARD" | awk 'NR == 2 { print $2 }') in vfat|exfat|fuseblk) ;; *) die "that is not a card that the camera has formatted" ;; esac
    RAW=$DEV
    ;;
*) die "this script is for a Mac or Linux. The instructions say what to do on Windows" ;;
esac
echo "Card: $CARD ($DEV)"

# The first sectors, before anything is written: is this a card at all?
echo "Looking at the card (this asks for your password) ..."
sudo dd if="$RAW" bs=512 count=24 2>/dev/null > "$T/old"
mark "$([ "$WHAT" = start ] && echo start || echo script)" "$T/old" "$T/new"

export COPYFILE_DISABLE=1               # no ._ files from a Mac
if [ "$WHAT" = start ]; then
    NEW=$HERE/card
    [ -f "$NEW/autoexec.bin" ] || die "the folder \"card\" has to lie beside this script, as it was in the zip"
    if [ $ALONE = 0 ]; then
        [ -f "$NEW/ML/modules/filmback.mo" ] && [ -f "$NEW/FILMBACK/FILMS.PAK" ] || die "Filmback is not in the folder \"card\" beside this script. Use the script from Filmback's zip"
        [ -f "$HERE/films-known.txt" ] || die "films-known.txt has to lie beside this script, as it was in the zip"
    fi
    if [ $ALONE = 1 ]; then
        [ ! -e "$CARD/ML/modules/filmback.mo" ] || die "Filmback is on this card. To try Magic Lantern by itself, format the card in the camera first"
        (cd "$NEW" && find autoexec.bin ML -type f ! -name '.*' ! -name 'filmback.*' | sed 's|^|./|') > "$T/list"
    else (cd "$NEW" && find . -type f ! -name '.*') > "$T/list"; fi
    need=$(du -sk "$NEW" | awk '{ print $1 + 1024 }'); free=$(df -Pk "$CARD" | awk 'NR == 2 { print $4 }')
    [ "$free" -gt "$need" ] || die "the card is full. It needs $((need / 1024)) MB"
    for f in "$CARD"/ML/SETTINGS/*.en "$CARD"/ML/SETTINGS/*.EN; do
        [ -f "$f" ] || continue
        m=$(basename "$f" | sed 's/\.[eE][nN]$//' | tr 'A-Z' 'a-z')
        [ "$m" = filmback ] || echo "Note: Magic Lantern's module \"$m\" is switched on on this card. It takes memory that the camera and Filmback need."
    done
    echo "Copying ..."
    rm -f "$CARD/script.req" "$CARD/extend.m" "$CARD/ML/modules/LOADING.LCK"
    # A film that somebody has changed is theirs and stays. films-known.txt has every version of every film
    # that ever came with Filmback; what isn't in there is somebody's own.
    known() { grep -qx "$(cksum < "$1" | awk '{ print $1, $2 }') $2" "$HERE/films-known.txt"; }
    : > "$T/kept"
    while read -r f; do
        case $f in ./FILMBACK/FILMS/*)
            n=$(basename "$f")
            if [ -f "$CARD/$f" ] && ! cmp -s "$NEW/$f" "$CARD/$f" && ! known "$CARD/$f" "$n"; then
                echo "You have changed $n, so yours stays. Filmback's is in the folder card/FILMBACK/FILMS."
                echo "$f" >> "$T/kept"
                continue
            fi ;;
        esac
        mkdir -p "$CARD/$(dirname "$f")" && cp "$NEW/$f" "$CARD/$f" || die "$f can't be written"
    done < "$T/list" || exit 1
    # Films that Filmback doesn't have any more go, unless they were changed
    for old in "$CARD"/FILMBACK/FILMS/*; do
        n=$(basename "$old")
        [ -f "$old" ] && [ ! -e "$NEW/FILMBACK/FILMS/$n" ] && known "$old" "$n" && rm -f "$old"
    done
    sync
    while read -r f; do grep -qxF "$f" "$T/kept" || cmp -s "$NEW/$f" "$CARD/$f" || die "$f arrived damaged. Try again, or another card"; done < "$T/list" || exit 1
else
    # A card that starts Magic Lantern is not one for scripts
    [ ! -e "$CARD/autoexec.bin" ] || die "Magic Lantern is on this card. Use another one, or format this one in the camera first"
    case $WHAT in
    check) DO='CamInfo_Debug(1)' ;;
    on) DO='EnableBootDisk()' ;;
    off) DO='DisableBootDisk()' ;;
    esac
    printf 'for DC_scriptdisk' > "$CARD/script.req" || die "the card can't be written"
    printf 'private sub Initialize()\n    %s\nend sub\n' "$DO" > "$CARD/extend.m" || die "the card can't be written"
fi
rm -f "$CARD"/._* 2>/dev/null
sync

if [ "$(uname -s)" = Darwin ]; then diskutil unmount "$DEV" > /dev/null || die "the card is in use. Close the windows that show it, and try again"
else sudo umount "$CARD" || die "the card is in use"; fi
# Once more, now that nobody writes to it: some of it may have changed
sudo dd if="$RAW" bs=512 count=24 2>/dev/null > "$T/old"
mark "$([ "$WHAT" = start ] && echo start || echo script)" "$T/old" "$T/new"
if cmp -s "$T/old" "$T/new"; then echo "It is marked already."
else
    echo "Marking ..."
    sudo dd if="$T/new" of="$RAW" bs=512 count=24 conv=notrunc 2>/dev/null || die "the card can't be marked"
    sync
    sudo dd if="$RAW" bs=512 count=24 2>/dev/null > "$T/check"
    if ! cmp -s "$T/new" "$T/check"; then
        sudo dd if="$T/old" of="$RAW" bs=512 count=24 conv=notrunc 2>/dev/null
        die "the mark did not stay; what was there has been put back"
    fi
fi
[ "$(uname -s)" = Darwin ] && diskutil eject "$DEV" > /dev/null 2>&1
echo "The card is ready."
case $WHAT in
check) echo "In the camera: switch on, PLAY, SET, wait a few seconds, switch off. Then: sh prepare-card.sh read $CARD" ;;
on|off) echo "In the camera: switch on, PLAY, SET once, wait a few seconds, switch off." ;;
esac
exit 0
