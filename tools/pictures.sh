#!/bin/sh
# Takes the pictures of every page with the practice card, and puts the ones the read-me shows into docs/screenshots.
set -e
cd "$(dirname "$0")/.."
./gradlew -q :app:testDebugUnitTest --tests '*ScreensTest*' -Proborazzi.test.record=true
for p in dark/14-modules dark/15-fine dark/30-learn dark/32-topic-first dark/41-install dark/01-camera light/51-library light/76-start-bad light/116-hunt-2 light/122-test-bad light/126-compare light/130-films; do
    cp "app/build/pictures/$p.png" "docs/screenshots/mobile-$(echo "$p" | tr / -).png"
done
cp app/build/pictures/wide/15-fine.png docs/screenshots/tablet-15-fine.png
