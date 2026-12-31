/*
 * Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
 * Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
 *
 * This file is part of Super Wallpapers for Samsung.
 *
 * Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Super Wallpapers for Samsung is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package android.provider;

import android.content.ContentResolver;
import android.net.Uri;

import io.github.samsungsuperwallpapers.shim.Bridge;

/** Stands in for Settings.Global inside converted wallpapers. The odd name is what the converter renames to. */
public final class Settings$Globam {
    public static final Uri CONTENT_URI = Settings.Global.CONTENT_URI;

    private Settings$Globam() {}

    public static String getString(ContentResolver resolver, String name) {
        String value = Bridge.get(resolver, name);
        return value != null ? value : Settings.Global.getString(resolver, name);
    }

    public static int getInt(ContentResolver resolver, String name, int def) {
        String value = Bridge.get(resolver, name);
        return value != null ? Integer.parseInt(value) : Settings.Global.getInt(resolver, name, def);
    }

    public static int getInt(ContentResolver resolver, String name) throws Settings.SettingNotFoundException {
        String value = Bridge.get(resolver, name);
        return value != null ? Integer.parseInt(value) : Settings.Global.getInt(resolver, name);
    }

    public static long getLong(ContentResolver resolver, String name, long def) {
        String value = Bridge.get(resolver, name);
        return value != null ? Long.parseLong(value) : Settings.Global.getLong(resolver, name, def);
    }

    public static long getLong(ContentResolver resolver, String name) throws Settings.SettingNotFoundException {
        String value = Bridge.get(resolver, name);
        return value != null ? Long.parseLong(value) : Settings.Global.getLong(resolver, name);
    }

    public static float getFloat(ContentResolver resolver, String name, float def) {
        String value = Bridge.get(resolver, name);
        return value != null ? Float.parseFloat(value) : Settings.Global.getFloat(resolver, name, def);
    }

    public static float getFloat(ContentResolver resolver, String name) throws Settings.SettingNotFoundException {
        String value = Bridge.get(resolver, name);
        return value != null ? Float.parseFloat(value) : Settings.Global.getFloat(resolver, name);
    }

    public static boolean putString(ContentResolver resolver, String name, String value) {
        return Bridge.put(name, value);
    }

    public static boolean putInt(ContentResolver resolver, String name, int value) {
        return Bridge.put(name, Integer.toString(value));
    }

    public static boolean putLong(ContentResolver resolver, String name, long value) {
        return Bridge.put(name, Long.toString(value));
    }

    public static boolean putFloat(ContentResolver resolver, String name, float value) {
        return Bridge.put(name, Float.toString(value));
    }

    public static Uri getUriFor(String name) {
        return Settings.Global.getUriFor(name);
    }
}
