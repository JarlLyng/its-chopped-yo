#!/bin/zsh
# Raw App Store captures for one simulator (hub DESIGN.md, "Recipe for an app repo").
#
#   appstore/capture.sh <simulator UDID> <ItsChoppedYo.app, a Debug build> <out dir> [screen ...]
#
# Sets US English and light mode, makes the sample sounds (make_samples.py), puts them in the app's
# Documents/Screenshots, sets a clean status bar, then starts the app once per screen with `-screenshots -screen <name>`
# (Screenshots.swift, Debug builds only) and saves <out dir>/<screen>.png.
set -euo pipefail

dev=$1 app=$2 out=$3
shift 3
screens=(${@:-file slices edit chain batch customPreset})
bundle=com.iamjarl.itschoppedyo
here=${0:A:h}

xcrun simctl bootstatus "$dev" -b >/dev/null
# The store page is English: US date and time in the status bar, light mode as in the app's own look.
if [[ $(xcrun simctl spawn "$dev" defaults read -g AppleLocale 2>/dev/null) != en_US ]]; then
  xcrun simctl spawn "$dev" defaults write -g AppleLanguages -array en-US
  xcrun simctl spawn "$dev" defaults write -g AppleLocale -string en_US
  xcrun simctl shutdown "$dev"
  xcrun simctl bootstatus "$dev" -b >/dev/null
fi
xcrun simctl ui "$dev" appearance light
xcrun simctl install "$dev" "$app"
data=$(xcrun simctl get_app_container "$dev" "$bundle" data)
rm -rf "$data/Documents/Screenshots"
python3 "$here/make_samples.py" "$data/Documents/Screenshots"
xcrun simctl status_bar "$dev" override --time 9:41 --dataNetwork wifi --wifiMode active --wifiBars 3 \
  --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100
mkdir -p "$out"
for s in $screens; do
  xcrun simctl terminate "$dev" "$bundle" 2>/dev/null || true
  xcrun simctl launch "$dev" "$bundle" -screenshots -screen "$s" >/dev/null
  sleep 4
  xcrun simctl io "$dev" screenshot "$out/$s.png" >/dev/null
  echo "$out/$s.png"
done
