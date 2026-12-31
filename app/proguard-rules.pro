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

# apksig reads and writes certificates through annotated fields and reflection.
-keepattributes RuntimeVisibleAnnotations
-keep class com.android.apksig.internal.** { *; }

# Optional codecs of commons-compress. APKs only use "stored" and "deflated".
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.tukaani.xz.**
-dontwarn org.objectweb.asm.**

# Vector loads this class by the name in META-INF/xposed/java_init.list and brings the classes it extends.
-keep class io.github.samsungsuperwallpapers.xposed.AodModule { *; }
-dontwarn io.github.libxposed.**
