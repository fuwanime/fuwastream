#!/usr/bin/env bash
# Installs the APK on the CI emulator, walks the main screens and captures screenshots.
# Fails if the app process crashes at any point.
set -uo pipefail

APK="$1"
OUT="${2:-screenshots}"
PKG=com.fuwanime.app
mkdir -p "$OUT"

adb install -r "$APK"
adb logcat -c

shot() {
  sleep "${2:-2}"
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "captured $1"
}

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
}

# Centre of the first node in the last dump whose text or content-desc is $1 (or starts with it, for "x*").
find_xy() {
  python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
needle = sys.argv[1].lower()
for n in ET.parse('/tmp/ui.xml').iter('node'):
    labels = [(n.get('text') or '').lower(), (n.get('content-desc') or '').lower()]
    exact = needle in labels
    if exact or (needle.endswith('*') and any(l.startswith(needle[:-1]) for l in labels)):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
}

# Taps the first on-screen node whose text or content-desc contains $1.
tap() {
  dump_ui
  # A slow emulator shows "Pixel Launcher isn't responding" over the app; wait it out or every tap misses.
  if grep -q "isn't responding" /tmp/ui.xml; then
    local w; w=$(find_xy "wait")
    [ -n "$w" ] && adb shell input tap $w
    sleep 3; dump_ui
  fi
  local xy; xy=$(find_xy "$1")
  if [ -z "$xy" ]; then echo "not found: $1"; return 1; fi
  adb shell input tap $xy
  echo "tapped '$1' at $xy"
}

alive() {
  if ! adb shell pidof "$PKG" >/dev/null; then
    echo "::error::App process died"
    adb logcat -d -b crash | tail -80
    exit 1
  fi
}

adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
# The app follows the system language; the walk taps Indonesian labels, so pin the app to Indonesian.
adb shell cmd locale set-app-locales "$PKG" --locales id || true
# Home screen first, so the launcher icon is captured with the app installed.
adb shell input keyevent KEYCODE_HOME; sleep 3; shot 00-launcher 1
adb shell am start -W -n "$PKG/com.fuwanime.MainActivity"
# Fresh installs show the one-time 13+ gate; capture it, then clear it before walking the app.
sleep 6; tap "Wait" >/dev/null 2>&1 || true
shot 01a-age-gate 1
tap "Saya berusia 13 tahun atau lebih — Lanjutkan" || true
# Then the three first-run steps (content, backup folder, notifications); without this the walk never reaches Home.
for _ in 1 2 3; do sleep 1; tap "Lewati"; done
shot 01-home 15; alive
adb shell input swipe 540 1600 540 500 400
shot 02-home-scrolled 3; alive

tap "Jelajah" && shot 03-explore 8; alive
tap "Action" && shot 04-explore-action 8; alive
# Clear the genre, then filter by type on the server.
tap "Action" && tap "Tipe" && sleep 1 && tap "Film" && shot 04b-explore-film 8; alive
tap "Jadwal" && shot 05-schedule 8; alive
tap "Koleksi" && shot 06-library 3; alive
tap "Beranda" && sleep 3
tap "Pengaturan" && shot 07-settings 3; alive
# Legal screens live below the fold; scroll until the row is on screen.
for _ in 1 2 3 4; do tap "Kebijakan Privasi" && break; adb shell input swipe 540 1600 540 800 300; sleep 1; done
shot 07b-privacy 4; alive
adb shell input keyevent KEYCODE_BACK; sleep 2
# Delete-all-data: open the confirmation, confirm it, and capture the result snackbar.
for _ in 1 2 3 4 5; do tap "Hapus semua data" && break; adb shell input swipe 540 1600 540 800 300; sleep 1; done
shot 07c-delete-dialog 2
tap "Hapus" || true
shot 07d-deleted 3; alive
adb shell input keyevent KEYCODE_BACK; sleep 2

# Open the first hero title and start playback.
adb shell input swipe 540 500 540 1600 300; sleep 2
tap "Tonton" && shot 08-detail 10; alive
adb shell input swipe 540 1600 540 700 400
shot 09-detail-episodes 3; alive
tap "Download" && shot 09b-detail-download 10; alive
# Downloads ask where to save; keep this episode in the app.
tap "App (privat)" >/dev/null 2>&1 || true; sleep 2
adb shell input swipe 540 700 540 1600 400; sleep 2
{ tap "Tonton EP*" || tap "Tonton Ep*"; } && shot 10-player 20; alive
adb shell input tap 540 300
shot 11-player-controls 1; alive
# Seek checks. Controls auto-hide, so re-show them before each interaction.
controls() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml | grep -q 'Maju 10 detik' || { adb shell input tap 540 300; sleep 0.5; }
}
sleep 1                                        # seek right after start: index may not be loaded yet
controls; tap "Maju 10 detik"
sleep 8
controls; tap "Maju 10 detik"; tap "Maju 10 detik"
sleep 3
controls; adb shell input swipe 120 704 560 704 400   # drag the seek bar to ~half
sleep 5
controls; shot 11b-after-seek 1; alive
controls; tap "Pengaturan video" && sleep 2 && adb shell input swipe 540 2000 540 1200 300 && sleep 1 && tap "1.5x" && sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 3
controls; shot 11c-after-speed 1; alive
adb logcat -d -s FuwaPlayer:D ExoPlayerImpl:* MatroskaExtractor:* | tail -40
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
shot 12-player-landscape 6; alive
adb shell settings put system user_rotation 0
sleep 3; alive

# Downloads tab in Koleksi.
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Koleksi" && sleep 2 && tap "Unduhan*" && shot 13-downloads 15; alive

# Promo shots (also used for the promo video): each section starts from a fresh launch so one miss never derails the rest.
relaunch() { adb shell am force-stop "$PKG"; adb shell am start -W -n "$PKG/com.fuwanime.MainActivity" >/dev/null; sleep 12; }
# Bottom-nav tabs and other targets are tapped by label; a poster is tapped by offset under a section title.
tap_below() { tap "$1" >/dev/null 2>&1 || true; local y; y=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
needle = sys.argv[1].lower()
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if needle in [(n.get('text') or '').lower(), (n.get('content-desc') or '').lower()]:
        print(re.findall(r'\d+', n.get('bounds'))[3]); break
PY
); adb shell input tap 180 $(( ${y:-500} + 220 )); }

relaunch; tap "Tonton" && shot 20-anime-detail 10; alive
tap "Tonton EP*" || tap "Tonton*" || tap "Lanjutkan*"; shot 21-player 20; alive
adb shell input tap 540 400; shot 21b-player-controls 1; alive
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input swipe 540 1700 540 600 400; shot 20b-anime-episodes 3; alive

relaunch; tap "Manga" && shot 22-manga-tab 15; alive
adb shell input swipe 540 1500 540 800 400; shot 22b-manga-shelves 4; alive
relaunch; tap "Manga"; sleep 12; tap "Demonic Emperor" || tap_below "Populer di Indonesia"; shot 23-manga-detail 12; alive
adb shell input swipe 540 1600 540 700 400; shot 23b-manga-chapters 3; alive
tap "Unduh*" && shot 23c-download-dialog 3; alive
adb shell input keyevent KEYCODE_BACK; sleep 1
tap "Mulai baca" || tap "Ch. 1"; shot 24-manga-reader 15; alive
adb shell input swipe 540 1700 540 300 300; shot 24b-manga-reader-scroll 5; alive
relaunch; tap "Manga"; sleep 10; tap "Manhwa" && shot 22c-manga-manhwa 12; alive
relaunch; tap "Manga"; sleep 10; tap "Cari manga" && adb shell input text "berserk" && shot 25-manga-search 12; alive
relaunch; tap "Koleksi"; sleep 3; tap "Statistik*" && shot 26-stats 6; alive

adb logcat -d -b crash | tail -40
echo "Smoke test passed"
