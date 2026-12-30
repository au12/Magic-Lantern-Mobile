# What is inside

| | | License |
|---|---|---|
| Magic Lantern 5.130 for the EOS R, by riz and the Magic Lantern team | [source](https://github.com/rizmarino/magiclantern-eosr), commit `07e85fc67fb59e63071d04d144c12ffe4fa06000`, unchanged | GPL 2 or later |
| The Film Lab with 35 films, and the engines of both cameras in it | [source](https://github.com/au12/Filmback), commit `3039ded` (0.5.0). `lab/cameras.json` there says which engines | GPL 2 or later, films CC BY-SA 4.0 |
| Barlow, the letters | [source](https://github.com/jpt/barlow) | [OFL 1.1](OFL-Barlow.txt) |
| Jetpack Compose and Kotlin | | Apache 2.0 |

`kits/eosr.zip` is Magic Lantern as it was built for [Filmback for the EOS R 0.1.0](https://github.com/au12/Filmback-EOSR/releases), taken out of that zip by `tools/kit.py`, with its license in it. Filmback itself isn't in the app: it is downloaded from its releases ([EOS R](https://github.com/au12/Filmback-EOSR), [EOS 5D](https://github.com/au12/Filmback-5DC); GPL 2 or later, films CC BY-SA 4.0). `core/src/test/kits` has both for the tests.

Where Magic Lantern's mark lies on a card comes from its own card scripts, by its team and by kitor.

`filmlab/lab` is made by `tools/filmlab.py`, which lists every place that differs from the page on the web: where it saves, shares and speaks of a browser.

## The photos on the practice card

`aurora`, `flowers`, `owl`: NASA, public domain. `bridge`, `dunes`, `hall`, `valley`: Carol M. Highsmith, who gave their photos to the Library of Congress, public domain. `rocket`: SpaceX, public domain. `cat`: Stefan van der Walt, CC0. `coffee`: Rachel Michetti, courtesy of Pikolo Espresso Bar, CC0. The links are in [Filmback's list](https://github.com/au12/Filmback-EOSR/blob/main/docs/photos/README.md). The film creator has `flowers`, `hall`, `bridge` and `fireworks` as raws, and the samples of the Film Lab, from the same sources; [its own list](../filmlab/lab/photos/README.md) has them. None of them has anything to do with this app.
