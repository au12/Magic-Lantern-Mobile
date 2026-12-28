#!/bin/sh
# Takes the pictures of every page with the practice card, and puts the ones the read-me shows into docs/screenshots.
set -e
cd "$(dirname "$0")/.."
./gradlew -q :app:testDebugUnitTest --tests '*ScreensTest*' -Proborazzi.test.record=true
for p in dark/01-reader dark/04-found dark/05-fix dark/08-fixed dark/06-photos dark/09-modules light/04-found light/08-fixed light/11-more light/13-load light/15-help; do
    cp "app/build/pictures/$p.png" "docs/screenshots/mobile-$(echo "$p" | tr / -).png"
done
cp app/build/pictures/wide/08-fixed.png docs/screenshots/tablet-08-fixed.png
