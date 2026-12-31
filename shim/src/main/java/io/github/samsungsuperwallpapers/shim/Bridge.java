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

package io.github.samsungsuperwallpapers.shim;

import android.app.Application;
import android.content.ContentResolver;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.util.Log;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Answers the few system settings that only exist on the phones of the wallpaper's maker.
 *
 * The converter redirects every Settings.Secure/System/Global call of a wallpaper to the
 * Settings$Securf/Systen/Globam classes next to this one, which ask here first.
 */
public final class Bridge {
    static final Uri PROVIDER = Uri.parse("content://io.github.huseyinymk.superwallpapers.settings");
    private static final String FLYME = "io.github.huseyinymk.superwallpapers.flyme";
    private static final String HOME_POSITION = "_super_wallpaper_home_position";

    /** Values the wallpaper wrote itself. A normal app may not write real system settings. */
    private static final Map<String, String> written = new ConcurrentHashMap<>();

    static {
        try {
            // The settings calls that lead here carry no context.
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (!FLYME.equals(app.getPackageName())) { // Meizu's follow the screen and the lock by themselves
                Restarter.install(app);
                UnlockNotifier.install(app);
            }
            NightMode.install(app);
            Animations.install(app);
            Quality.install(app);
            Brightness.install(app);
            Preview.install(app);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("SuperWallpaperShim", "The wallpaper will not follow previews, unlocking or the night mode", e);
        }
    }

    private Bridge() {}

    /** The value for a Xiaomi-only setting, or null when the real system setting should be read. */
    public static String get(ContentResolver resolver, String name) {
        switch (name) { // questions that the converter put into the code, under names the code already had
            case "choreographer": // Earth and Moon, before every frame: skip it?
            case "Fluency_Test:refresh_rate_range:30": // Snow Mountain
                return Quality.skipsFrame() ? "1" : "0";
            case "refresh_rate": // Saturn and Mars
                return String.valueOf(Quality.framesPerSecond());
        }
        Preview.onQuestion();
        String value = written.get(name);
        if (value != null) return value;
        switch (name) {
            case "doze_always_on":
                Restarter.onAodQuestion();
                NightMode.update();
                Animations.onScreenChange();
                Brightness.onScreenChange();
                // Fall through: play the AOD scene on sleep and the AOD -> lock animation on wake-up.
            case "aod_using_super_wallpaper":
                return "1";
            case "lock_wallpaper_provider_authority":
                // "The lock screen shows this live wallpaper", otherwise the wake-up animation is skipped.
                return "com.android.thememanager.theme_lock_live_wallpaper";
            case "alive_wallpaper_position":
                return aodPosition();
            default:
                return name.endsWith(HOME_POSITION) ? homePosition(resolver) : null;
        }
    }

    /** Where Meizu's wallpapers draw their AOD scene: behind the clock. Their own value only fits screens of 1080 pixels. */
    private static String aodPosition() {
        DisplayMetrics screen = Resources.getSystem().getDisplayMetrics();
        int width = Math.min(screen.widthPixels, screen.heightPixels);
        int start = width * 3 / 10;
        int end = width * 7 / 10;
        return start + "|" + start + "|" + end + "|" + end;
    }

    public static boolean put(String name, String value) {
        if (value == null) written.remove(name);
        else written.put(name, value);
        return true;
    }

    /** The landing position chosen in the Super Wallpapers for Samsung app. */
    private static String homePosition(ContentResolver resolver) {
        Bundle choices = choices(resolver);
        return choices == null ? null : String.valueOf(choices.getInt("position"));
    }

    /** Runs [action] when the user changes a choice. Android refuses that while the app is not installed, as after removing it. */
    static void onChoice(Application app, Handler handler, Runnable action) {
        try {
            app.getContentResolver().registerContentObserver(PROVIDER, true, new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    action.run();
                }
            });
        } catch (SecurityException e) {
            Log.i("SuperWallpaperShim", "Without the app, the wallpaper uses the default settings");
        }
    }

    /** What the user chose in the app, or null when it is not installed. */
    static Bundle choices(ContentResolver resolver) {
        try {
            return resolver.call(PROVIDER, "choices", null, null);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
