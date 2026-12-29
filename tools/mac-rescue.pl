#!/usr/bin/perl
# Copies the photos off a FAT32 camera card, also when the card's lists are damaged or point to the wrong place.
# For a Mac, with nothing to install. It only ever READS the card: the card is opened for reading, and nothing else.
#
#   sudo perl mac-rescue.pl                   finds the card and copies its photos to a folder in your home folder
#   sudo perl mac-rescue.pl /dev/rdisk4       this card
#   perl mac-rescue.pl card.img OUT-FOLDER    an image of a card
#
# How: it goes through the card for what begins like a photo (CR3, CR2, JPG, MP4, MOV), and lets the photo say itself
# how long it is. The folders of the camera are found the same way, and give the names back.
use strict; use warnings;
use Fcntl qw(:seek O_RDONLY);
use POSIX qw(mktime);
$| = 1;
my ($card, $out) = @ARGV;
my $S = 512; my $STEP = 8192;             # sectors in one go: 4 MB
my @KINDS = ('crx ', 'mp41', 'mp42', 'isom', 'avc1', 'qt  ');
my %BOX = map { $_ => 1 } qw(ftyp moov mdat uuid free skip meta udat wide moof mfra sidx);

sub size { my $n = shift; $n >= 1e9 ? sprintf("%.1f GB", $n / 1e9) : $n >= 1e6 ? sprintf("%.0f MB", $n / 1e6) : sprintf("%.0f KB", $n / 1e3) }
sub stop { print "\n$_[0]\n"; exit 1 }

# ---- which card

sub disks {
    my @d;
    for my $n (split /\n/, `ls /dev 2>/dev/null`) {
        next unless $n =~ /^disk\d+$/;
        my $i = `diskutil info $n 2>/dev/null`;
        next if $i =~ /Virtual:\s+Yes/;
        next unless $i =~ /Disk Size:.*?\((\d+) Bytes\)/;
        my $bytes = $1;
        next if $bytes < 1e9 || $bytes > 1.1e12;
        my $removable = $i =~ /Removable Media:\s+(Removable|Yes)/ || $i =~ /Protocol:\s+(USB|Secure Digital)/ || $i =~ /Device Location:\s+External/;
        next unless $removable;
        my ($name) = $i =~ /Media Name:\s+(.+)/;
        push @d, { dev => "/dev/r$n", bytes => $bytes, name => $name || 'card' };
    }
    return @d;
}

my $bytes = 0;
if (!$card) {
    stop("This part needs a Mac. Elsewhere: perl mac-rescue.pl card.img OUT-FOLDER") if $^O ne 'darwin';
    stop("Please start it with sudo, or it may not read the card:\n\n   sudo perl $0") if $> != 0;
    my @d = disks();
    stop("No card found. Put it into the Mac and start this again.") if !@d;
    my $k = 0;
    if (@d > 1) {
        print "Which one is the card?\n";
        for my $i (0 .. $#d) { printf "  %d  %s, %s (%s)\n", $i + 1, $d[$i]{name}, size($d[$i]{bytes}), $d[$i]{dev} }
        print "Number: "; my $a = <STDIN> // ''; $a =~ s/\D//g;
        stop("Nothing chosen.") if $a eq '' || $a < 1 || $a > @d;
        $k = $a - 1;
    }
    $card = $d[$k]{dev}; $bytes = $d[$k]{bytes};
    printf "Card: %s, %s (%s)\n", $d[$k]{name}, size($bytes), $card;
}
elsif ($card =~ m{^/dev/r?(disk\d+)$}) { my $i = `diskutil info $1 2>/dev/null`; $bytes = $1 if $i =~ /Disk Size:.*?\((\d+) Bytes\)/; $card =~ s{/dev/disk}{/dev/rdisk} }
sysopen(my $f, $card, O_RDONLY) or stop("The Mac doesn't let me read the card: $!.\n\nSystem Settings > Privacy & Security > Full Disk Access: switch Terminal on, close Terminal, open it again and start this once more.\nYou can switch it off again afterwards.");
binmode $f;
$bytes ||= -s $card or stop("I can't tell how large $card is.");
my $sectors = int($bytes / $S);

my (%bad);
sub get { # sectors, always whole ones: a Mac's raw device takes nothing else
    my ($lba, $n) = @_;
    $n = $sectors - $lba if $lba + $n > $sectors;
    return '' if $n <= 0;
    my $b = '';
    sysseek($f, $lba * $S, SEEK_SET);
    my $r = sysread($f, $b, $n * $S);
    return $b if defined $r && $r == $n * $S;
    if ($n == 1) { $bad{$lba} = 1; return "\0" x $S }
    my $h = int($n / 2); # a part of it can't be read: find out which
    return get($lba, $h) . get($lba + $h, $n - $h);
}
sub peek { my ($lba, $at, $n) = @_; my $a = $lba + int($at / $S); my $o = $at % $S; return substr(get($a, int(($o + $n + $S - 1) / $S)), $o, $n) }

# ---- how long is it?

sub boxes { # CR3, MP4 and MOV are a row of boxes, and each says its length
    my ($lba) = @_;
    my $max = ($sectors - $lba) * $S; my $at = 0; my ($mdat, $moov) = (0, 0); my $brand = '';
    for (1 .. 4096) {
        last if $at + 16 > $max;
        my $h = peek($lba, $at, 16);
        my ($n, $type) = unpack('N a4', $h);
        last unless $BOX{$type};
        if ($n == 1) { my ($hi, $lo) = unpack('N N', substr($h, 8)); $n = $hi * 4294967296 + $lo }
        last if $n < 8 || $at + $n > $max;
        $brand = substr($h, 8, 4) if $type eq 'ftyp';
        last if $type eq 'ftyp' && $at > 0;
        $mdat = 1 if $type eq 'mdat'; $moov = 1 if $type eq 'moov';
        $at += $n;
    }
    return unless $mdat && $moov;
    return ($brand eq 'crx ' ? 'CR3' : $brand eq 'qt  ' ? 'MOV' : 'MP4', $at);
}

sub jpeg {
    my ($lba) = @_;
    my $b = ''; my $have = 0; my $max = 64 * 1048576;
    my $need = sub { my $n = shift; while (length($b) < $n && length($b) < $max) { my $x = get($lba + length($b) / $S, 2048); return 0 if $x eq ''; $b .= $x } return length($b) >= $n };
    my $at = 2;
    for (1 .. 65536) {
        return unless $need->($at + 4);
        return if ord(substr($b, $at, 1)) != 0xFF;
        my $t = ord(substr($b, $at + 1, 1));
        if ($t == 0xFF) { $at++; next }
        return ('JPG', $at + 2) if $t == 0xD9;
        if (($t >= 0xD0 && $t <= 0xD8) || $t == 1) { $at += 2; next }
        return if $t < 0xC0;
        $at += 2 + unpack('n', substr($b, $at + 2, 2));
        next if $t != 0xDA;
        while (1) {
            return unless $need->($at + 2);
            pos($b) = $at;
            if ($b =~ /\xFF[^\x00\xFF\xD0-\xD7]/g) { $at = pos($b) - 2; last }
            $at = length($b) - 1;
            return if length($b) >= $max;
            return unless $need->(length($b) + 1);
        }
    }
    return;
}

sub cr2 {
    my ($lba) = @_;
    my $h = get($lba, 256); my $d = unpack('V', substr($h, 4, 4)); my $end = 0;
    for (1 .. 6) {
        last if !$d || $d + 2 > length($h);
        my $n = unpack('v', substr($h, $d, 2)); last if $n > 200 || $d + 6 + $n * 12 > length($h);
        my %t;
        for my $i (0 .. $n - 1) { my ($tag, $ty, $c, $v) = unpack('v v V V', substr($h, $d + 2 + $i * 12, 12)); $v &= 0xFFFF if $ty == 3; $t{$tag} = $v if $c == 1 }
        for my $p ([0x111, 0x117], [0x201, 0x202]) { my ($a, $b) = @t{@$p}; $end = $a + $b if defined $a && defined $b && $a + $b > $end }
        $d = unpack('V', substr($h, $d + 2 + $n * 12, 4));
    }
    return $end > 100_000 ? ('CR2', $end) : ();
}

# ---- through the card

my (@found, @dirs, %taken);
my $until = 0;       # up to here everything belongs to a photo that was found
sub scan {
    my ($from, $to, $what) = @_;
    my $t0 = time; my $said = 0;
    for (my $s = $from; $s < $to; $s += $STEP) {
        my $n = $to - $s < $STEP ? $to - $s : $STEP;
        my $buf = get($s, $n);
        my %at;
        my $look = sub { my ($text, $off) = @_; my $p = -1; while (($p = index($buf, $text, $p + 1)) >= 0) { my $o = $p - $off; $at{$o / $S} = 1 if $o >= 0 && $o % $S == 0 } };
        $look->('ftyp', 4); $look->("\xFF\xD8\xFF", 0); $look->("II*\0\x10\0\0\0CR", 0); $look->('.          ', 0);
        for my $i (sort { $a <=> $b } keys %at) {
            my $lba = $s + $i; my $h = substr($buf, $i * $S, $S);
            if (substr($h, 0, 11) eq '.          ') { push @dirs, $lba if substr($h, 32, 11) eq '..         ' && ord(substr($h, 11, 1)) & 0x10; next }
            next if $lba < $until;
            my ($kind, $size) = substr($h, 4, 4) eq 'ftyp' ? boxes($lba) : substr($h, 0, 2) eq 'II' ? cr2($lba) : jpeg($lba);
            next unless $kind && $size >= 4096;
            push @found, { lba => $lba, kind => $kind, size => $size };
            $until = $lba + int(($size + $S - 1) / $S);
        }
        if (time != $said) {
            $said = time; my $did = $s + $n - $from; my $e = time - $t0;
            printf "\r%s: %d %%, %d photos and clips found%s     ", $what, 100 * $did / ($to - $from), scalar(@found), $e > 5 ? sprintf(', %d s left', $e * ($to - $from - $did) / $did) : '';
        }
    }
    printf "\r%s: done, %d photos and clips found                    \n", $what, scalar @found;
}

# ---- the names

sub names {
    my @e;
    for my $d (@dirs) {
        my $b = get($d, 64); my $k = 0; my $deleted;
        while ($k < 8 && substr($b, -32, 1) ne "\0") { my $x = get($d + 64 * ++$k, 64); last if $x eq '' || substr($x, 0, 11) !~ /^[\x20-\x7E\xE5]{11}$/; $b .= $x } # goes on right behind, mostly
        for (my $o = 64; $o + 32 <= length($b); $o += 32) {
            my $r = substr($b, $o, 32); last if substr($r, 0, 1) eq "\0";
            my $at = ord(substr($r, 11, 1)); next if $at & 0x18 || $at == 0x0F || substr($r, 0, 1) eq "\xE5";
            my ($n, $x) = (substr($r, 0, 8), substr($r, 8, 3)); s/ +$// for $n, $x;
            next unless "$n.$x" =~ /^[A-Z0-9_]+\.(CR3|CR2|JPG|MP4|MOV)$/;
            my $c = unpack('v', substr($r, 20, 2)) * 65536 + unpack('v', substr($r, 26, 2)); my $size = unpack('V', substr($r, 28, 4));
            push @e, { name => "$n.$x", kind => $x, c => $c, size => $size, time => unpack('V', substr($r, 22, 4)) } if $c >= 2 && $size;
        }
    }
    return if !@e;
    # where cluster 2 lies, and how large one is: whatever fits the most photos
    my %by; push @{ $by{$_->{size}} }, $_ for @e;
    my %votes;
    for my $p (@found) { for my $x (@{ $by{$p->{size}} || [] }) { for my $spc (64, 32, 16, 8, 128) { my $h = $p->{lba} - ($x->{c} - 2) * $spc; $votes{"$h $spc"}++ if $h > 0 } } }
    my %where = map { $_->{lba} => $_ } @found;
    for my $v (sort { $votes{$b} <=> $votes{$a} || $a cmp $b } keys %votes) {
        last if $votes{$v} < 2 && @found > 3;
        my ($h, $spc) = split / /, $v; my $any = 0;
        for my $x (@e) {
            my $p = $where{$h + ($x->{c} - 2) * $spc} or next;
            next if $p->{name} || $p->{kind} ne $x->{kind};
            $p->{name} = $x->{name}; $p->{time} = $x->{time}; $p->{size} = $x->{size} if $x->{size} > $p->{size} && $p->{kind} ne 'CR3'; $any = 1;
        }
        last if !$any;
    }
}

# ---- onto the Mac

my ($uid, $gid) = (-1, -1); my %done; my $copied = 0; my $failed = 0;
sub folder {
    return if $out && -d $out;
    if (!$out) {
        my $home = $ENV{HOME}; if ($ENV{SUDO_USER}) { my @p = getpwnam($ENV{SUDO_USER}); $home = $p[7] if @p; ($uid, $gid) = @p[2, 3] if @p }
        my @t = localtime; $out = sprintf("%s/Card photos %04d-%02d-%02d %02d.%02d", $home, $t[5] + 1900, $t[4] + 1, @t[3, 2, 1]);
    }
    mkdir $out or stop("I can't make the folder $out: $!"); chown $uid, $gid, $out if $uid >= 0;
}
sub save {
    my @new = grep { !$_->{saved} } @found; return if !@new;
    folder();
    my $all = 0; $all += $_->{size} for @new;
    my ($free) = `df -k "$out" 2>/dev/null` =~ /\n\S.*?\s\d+\s+\d+\s+(\d+)\s/; # in KB
    stop(sprintf("The photos need %s, but only %s are free on the Mac.", size($all), size($free * 1024))) if defined $free && $free * 1024 < $all + 5e8;
    my $k = 0; my $lost = 0;
    for my $p (@new) {
        printf "\rCopying %d of %d     ", ++$k, scalar @new;
        my $name = $p->{name} || sprintf('FOUND_%010d.%s', $p->{lba}, $p->{kind});
        my $to = $name; my $i = 1; while ($done{lc $to} || -e "$out/$to") { $i++; ($to = $name) =~ s/(\.\w+)$/-$i$1/ }
        $done{lc $to} = 1;
        if (!open(my $o, '>', "$out/$to")) { stop("I can't write $out/$to: $!") }
        else {
            binmode $o; my $left = $p->{size}; my $s = $p->{lba};
            while ($left > 0) { my $b = get($s, 2048); last if $b eq ''; $b = substr($b, 0, $left) if length($b) > $left; print $o $b or stop("The Mac has no room left: $!"); $left -= length $b; $s += 2048 }
            close $o or stop("The Mac has no room left: $!");
            if ($left > 0 || -s "$out/$to" != $p->{size}) { $failed++ } else { $copied++; $p->{saved} = 1 }
        }
        chown $uid, $gid, "$out/$to" if $uid >= 0;
        if (my $w = $p->{time}) { # when it was taken, as the camera noted it
            my $t = mktime(($w & 31) * 2, $w >> 5 & 63, $w >> 11 & 31, $w >> 16 & 31, ($w >> 21 & 15) - 1, ($w >> 25) + 80, 0, 0, -1);
            utime $t, $t, "$out/$to" if defined $t && $t > 0;
        }
    }
    print "\r                              \r";
}

print "The card is only read. Nothing is written to it.\n\n";
my $first = int(8e9 / $S); $first = $sectors if $first > $sectors;
$first = 0 if $first < 1; # the beginning of a card is where cameras put the photos
scan(1, $first, sprintf('The first %s', size($first * $S)));
names(); save();
if ($first < $sectors) {
    print scalar(@found) ? sprintf("%d saved so far.\n", $copied) : "Nothing yet.\n";
    print "The rest of the card may hold older, deleted photos. Search it too? It takes some minutes. [Return = yes, n = no] ";
    my $a = <STDIN>; $a = 'n' if !defined $a;
    if ($a !~ /^\s*n/i) { scan($first, $sectors, 'The rest'); names(); save() }
}
my %n; $n{$_->{kind}}++ for @found; my $names = grep { $_->{name} } @found;
print "\n";
stop("No photos found.") if !@found;
printf "%d files copied: %s. %d of them with their own name.\n", $copied, join(', ', map { "$n{$_} $_" } sort keys %n), $names;
printf "%d could not be copied whole.\n", $failed if $failed;
printf "%d sectors of the card can't be read; the photos there have a gap.\n", scalar keys %bad if %bad;
print "They are in: $out\n";
if ($^O eq 'darwin') { system('open', $out) }
