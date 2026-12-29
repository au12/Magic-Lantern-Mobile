#!/bin/sh
# Takes the pictures of every page with the practice card, and puts the ones the read-me shows into docs/screenshots.
set -e
cd "$(dirname "$0")/.."
./gradlew -q :app:testDebugUnitTest --tests '*ScreensTest*' -Proborazzi.test.record=true
for p in dark/03-connected dark/07-searching dark/10-review dark/12-photos dark/13-verified dark/14-modules light/04-options light/05-found; do
    cp "app/build/pictures/$p.png" "docs/screenshots/mobile-$(echo "$p" | tr / -).png"
done
cp app/build/pictures/wide/05-found.png docs/screenshots/tablet-05-found.png
