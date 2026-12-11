# FuwaStream Desktop (KMP migration)

This is the start of the Kotlin Multiplatform desktop client. It is deliberately
separate from the Android `:app` module while the shared core is extracted.

## Modules

- `shared/` — `kotlin("multiplatform")`, common models and catalogue preview data.
- `desktopApp/` — Compose Multiplatform desktop shell, Material 3, FuwaStream home layout.

The project uses the repository's Gradle wrapper, so run commands from the repository root.

## Run

```bash
./gradlew -p desktop :desktopApp:run
```

The VLCJ player expects a VLC runtime. On Ubuntu/Debian, install it locally
without root:

```bash
desktop/scripts/install-vlc-runtime.sh
```

The default location is `~/.local/share/fuwastream/vlc`; override it with
`FUWA_VLC_ROOT`. On Windows/macOS install VLC normally (VLCJ discovers it).

`vlcProbe` checks that VLCJ can load and decode a test HLS stream:

```bash
./gradlew -p desktop :desktopApp:vlcProbe
```


## Package for the current OS

```bash
./gradlew -p desktop :desktopApp:packageDistributionForCurrentOS
```

Output is under `desktop/desktopApp/build/compose/binaries/`.

## Current scope

Implemented as a desktop shell:

- FuwaStream wordmark, search field, navigation rail
- home hero, continue-watching row, latest-episode grid
- donation card, light/dark system theme
- placeholder tabs for Explore/Schedule/Library

Not implemented yet:

- real API/catalogue repository (preview data is in `shared/CatalogPreview.kt`)
- video playback (the next spike is VLCJ with MP4/HLS and provider headers)
- downloads, QR transfer, app lock, AniList
- packaging/signing for Windows, macOS and Linux

## Migration rule

Do not move Android files wholesale. Extract pure models/network/storage into
`shared/` first, add `expect/actual` only at platform boundaries, and keep the
Android build green after each slice.
