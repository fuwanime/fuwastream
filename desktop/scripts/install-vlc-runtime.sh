#!/usr/bin/env bash
# Installs a local VLC runtime without root, used by the desktop VLCJ spike.
# The app looks in ~/.local/share/fuwastream/vlc unless FUWA_VLC_ROOT is set.
set -euo pipefail

DEST="${FUWA_VLC_ROOT:-$HOME/.local/share/fuwastream/vlc}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

PACKAGES=(
  libvlc5 libvlccore9 vlc-data vlc-plugin-base vlc-plugin-video-output
  libaribb24-0t64 libcddb2 libdca0 libdvbpsi10 libdvdnav4 libebml5 libfaad2
  libixml11t64 libkate1 liblirc-client0t64 liblua5.2-0 libmad0 libmatroska7
  libmpcdec6 libopenmpt-modplug1 libprotobuf-lite32t64 libresid-builder0c2a
  libsidplay2 libspatialaudio0t64 libupnp17t64 libxcb-keysyms1 libxcb-xv0
)

mkdir -p "$DEST" "$TMP/root"
cd "$TMP"
echo "Downloading VLC runtime packages..."
apt-get download "${PACKAGES[@]}"
for deb in ./*.deb; do
  dpkg-deb -x "$deb" "$TMP/root"
done
cp -a "$TMP/root/usr/." "$DEST/"

echo "VLC runtime installed at: $DEST"
echo "Run: FUWA_VLC_ROOT='$DEST' ./gradlew -p desktop :desktopApp:run"
