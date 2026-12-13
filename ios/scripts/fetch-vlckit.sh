#!/usr/bin/env bash
# Puts VideoLAN's MobileVLCKit (the VLC player for iPhone, LGPL) in ios/Vendor, from VideoLAN's
# own download server, as its CocoaPods listing names it. The build uses it for what Apple's player
# can't open (.ts links, .mkv films, rtmp/udp). Not kept in git.
set -euo pipefail
VERSION="${VLCKIT_VERSION:-3.7.5}"
cd "$(dirname "$0")/.."
if [ -d Vendor/MobileVLCKit.xcframework ]; then
  echo "MobileVLCKit already in Vendor"; exit 0
fi
SPEC=$(curl -fsSL "https://cdn.cocoapods.org/Specs/b/f/7/MobileVLCKit/$VERSION/MobileVLCKit.podspec.json")
echo "$SPEC"
URL=$(python3 -c 'import json,sys; print(json.loads(sys.argv[1])["source"]["http"])' "$SPEC")
case "$URL" in
  https://download.videolan.org/*) ;;
  *) echo "Unexpected download address: $URL"; exit 1 ;;
esac
SUM=$(python3 -c 'import json,sys; print(json.loads(sys.argv[1])["source"].get("sha256",""))' "$SPEC")
WORK=$(mktemp -d)
curl -fsSL "$URL" -o "$WORK/vlckit.archive"
GOT=$(shasum -a 256 "$WORK/vlckit.archive" | cut -d' ' -f1)
echo "Downloaded $URL"
echo "sha256 $GOT"
if [ -n "$SUM" ] && [ "$SUM" != "$GOT" ]; then echo "Checksum does not match the listing ($SUM)"; exit 1; fi
mkdir -p "$WORK/x" Vendor
tar -xf "$WORK/vlckit.archive" -C "$WORK/x"
FW=$(find "$WORK/x" -name 'MobileVLCKit.xcframework' -type d | head -1)
[ -n "$FW" ] || { echo "No MobileVLCKit.xcframework in the archive"; find "$WORK/x" -maxdepth 3; exit 1; }
mv "$FW" Vendor/
ls Vendor/MobileVLCKit.xcframework
find "$WORK/x" -maxdepth 2 -iname '*COPYING*' -o -maxdepth 2 -iname '*LICENSE*' | head -3
