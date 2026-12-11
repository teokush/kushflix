# KUSHFLIX

An original Android streaming-app foundation built with Kotlin, Jetpack Compose and AndroidX Media3.

## Current status
This is the first app foundation: a dark streaming-style home screen, bottom navigation and a build workflow. It does not yet include a production catalogue backend, accounts, licensed video hosting, subtitle selection or offline download management.

## Build
The GitHub Actions workflow builds a debug APK on pushes to `main`. Open **Actions → Build KUSHFLIX Android APK**, then download the `kushflix-debug-apk` artifact after a successful run.

## Content and rights
Only stream or distribute films and episodes that you own or are authorized to use, including public-domain or appropriately licensed works. Catalogue metadata and posters do not grant streaming or download rights.

## Planned milestones
1. Establish a reproducible Android build.
2. Add a catalogue API and search.
3. Add playback for authorized HLS/DASH or MP4 sources, with subtitle and audio-track selection.
4. Add secure authentication, profiles and watchlists.
5. Add managed offline downloads for authorized media.
6. Add an admin publishing workflow and production hosting.
