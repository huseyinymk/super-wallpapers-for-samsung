#!/bin/sh
# Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
# Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
#
# This file is part of Super Wallpapers for Samsung.
#
# Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, version 3.
#
# Super Wallpapers for Samsung is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
#
# SPDX-License-Identifier: GPL-3.0-only

# Rebuilds ../resources/fixture.apk. Needs ANDROID_HOME, JDK 11+ and aapt2/d8 from build-tools 36.0.0.
set -e
cd "$(dirname "$0")"
BT="$ANDROID_HOME/build-tools/36.0.0"; JAR="$ANDROID_HOME/platforms/android-36/android.jar"; OUT=../../../build/fixture
rm -rf "$OUT"; mkdir -p "$OUT/lib/arm64-v8a"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o "$OUT/fixture.apk" "$OUT/res.zip"
javac --release 11 -nowarn -cp "$JAR" -d "$OUT" src/example/Wallpaper.java
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 28 --lib "$JAR" --output "$OUT" "$OUT/example/Wallpaper.class"
printf 'not a real library' > "$OUT/lib/arm64-v8a/libfixture.so"
(cd "$OUT" && jar --update --no-manifest --file fixture.apk classes.dex && jar --update --no-manifest --no-compress --file fixture.apk lib/arm64-v8a/libfixture.so)
cp "$OUT/fixture.apk" ../resources/fixture.apk
