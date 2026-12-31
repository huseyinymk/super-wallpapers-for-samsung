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
import android.app.UiModeManager;
import android.app.WallpaperInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Gives the wallpaper the look the user wants: always day, always night, as the dark mode of the phone, or by the clock.
 *
 * The wallpapers follow the dark mode of their own process. Android 12 and newer let an app set that, and remember it.
 * But Xiaomi's engines look at the clock too: without dark mode they turn to night at nine in the evening, and Snow
 * Mountain has nine looks for the times of the day. So the process gets a time zone where it is the time that fits.
 */
final class NightMode {
    /** The fourth choice; the others are Android's `MODE_NIGHT_AUTO` for the phone's dark mode, `_NO` and `_YES`. */
    private static final int BY_CLOCK = UiModeManager.MODE_NIGHT_CUSTOM;
    /** All times are in minutes. */
    static final int DAY = 24 * 60;
    /** The time zone is only exact to a minute. */
    private static final int MARGIN = 2;
    /** The engines do not listen before they have started. */
    private static final long ENGINE_START = 1_000;
    /** Unity draws for a moment whenever it is told the time. */
    private static final int UNITY_STEP = 10;
    /** How much of the Moon's light stays at night. */
    private static final float MOONLIGHT = 0.2f;

    /**
     * Meizu's light wallpapers keep their day look. One UI takes the colour of the clock from their light picture
     * when they are applied, and nobody could read that dark clock on their night look.
     */
    private static final Set<String> ALWAYS_DAY = Set.of(
            "com.meizu.flyme.sdkstage.wallpaper.cosmic.CosmicWallpaperV4", // Beyond
            "com.flyme.alive.CosmicWallpaperV6", // Rush
            "com.flyme.alive.CosmicWallpaperV8", // Dawn
            "com.flyme.alive.CosmicWallpaperV9", // Space Silver
            "com.flyme.alive.CosmicWallpaperV15"); // White

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Application app;
    private static int choice = UiModeManager.MODE_NIGHT_AUTO;
    private static int dayStart;
    private static int nightStart;
    /** What Android and Unity were told last. */
    private static int toldAndroid = -1;
    private static int toldUnity = -1;
    private static boolean hasEngineStarted;

    private NightMode() {}

    static void install(Application application) {
        app = application;
        load();
        handler.postDelayed(() -> {
            hasEngineStarted = true;
            update();
        }, ENGINE_START);
        Bridge.onChoice(app, handler, NightMode::load);
        IntentFilter everyMinute = new IntentFilter(Intent.ACTION_TIME_TICK);
        everyMinute.addAction(Intent.ACTION_TIME_CHANGED);
        everyMinute.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                update();
            }
        }, everyMinute);
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                load(); // another wallpaper of the same package
            }
        }, new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        app.registerComponentCallbacks(new ComponentCallbacks() {
            @Override
            public void onConfigurationChanged(Configuration configuration) {
                update();
            }

            @Override
            public void onLowMemory() {}
        });
    }

    private static void load() {
        Bundle choices = Bridge.choices(app.getContentResolver());
        if (choices != null && Build.VERSION.SDK_INT >= 31) {
            choice = choices.getInt("night");
            dayStart = choices.getInt("day_start");
            nightStart = choices.getInt("night_start");
            for (WallpaperInfo active : Restarter.activeWallpapers(app)) {
                if (ALWAYS_DAY.contains(WallpaperFactory.classOf(active))) choice = UiModeManager.MODE_NIGHT_NO;
            }
        }
        update();
    }

    /** Also called when the wallpaper goes to sleep or wakes up. */
    static void update() {
        if (app == null) return;
        TimeZone.setDefault(null); // back to the phone's
        long now = System.currentTimeMillis();
        int time = (int) ((now + TimeZone.getDefault().getOffset(now)) / 60_000 % DAY);
        boolean isDay = choice == BY_CLOCK ? isDay(time, dayStart, nightStart)
                : choice == UiModeManager.MODE_NIGHT_AUTO ? !isDark() : choice == UiModeManager.MODE_NIGHT_NO;
        int mode = choice != BY_CLOCK ? choice : isDay ? UiModeManager.MODE_NIGHT_NO : UiModeManager.MODE_NIGHT_YES;
        if (mode != toldAndroid && Build.VERSION.SDK_INT >= 31) {
            app.getSystemService(UiModeManager.class).setApplicationNightMode(mode);
            toldAndroid = mode;
        }

        boolean isSnowMountain = app.getPackageName().endsWith(".snowmountain");
        int sunrise = (isSnowMountain ? 6 : 5) * 60;
        int sunset = (isSnowMountain ? 19 : 21) * 60;
        int engineTime = choice != BY_CLOCK ? middle(isDay ? sunrise : sunset, isDay ? sunset : sunrise)
                : isDay ? stretch(time, dayStart, nightStart, sunrise, sunset) : stretch(time, nightStart, dayStart, sunset, sunrise);
        setTimeZone(since((int) (now / 60_000 % DAY), engineTime));
        if (!hasEngineStarted) return;
        int step = since(toldUnity, engineTime);
        if (toldUnity < 0 || Math.min(step, DAY - step) >= UNITY_STEP) tellUnity(engineTime);
        if (app.getPackageName().endsWith(".moon")) lightMoon(isDay ? 1 : MOONLIGHT);
    }

    private static boolean isDark() {
        return (app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** From one time of the day to the next time it is another. */
    private static int since(int from, int to) {
        return Math.floorMod(to - from, DAY);
    }

    static boolean isDay(int time, int dayStart, int nightStart) {
        return since(dayStart, time) < since(dayStart, nightStart);
    }

    /** A time when a wallpaper clearly shows its day or night. */
    static int middle(int start, int end) {
        return (start + since(start, end) * 45 / 100) % DAY;
    }

    /** What time it is in the engine's day or night, which is longer or shorter than the user's. */
    static int stretch(int time, int start, int end, int engineStart, int engineEnd) {
        int length = since(start, end) == 0 ? DAY : since(start, end);
        int engineLength = since(engineStart, engineEnd) - 2 * MARGIN;
        return (engineStart + MARGIN + since(start, time) * engineLength / length) % DAY;
    }

    /** Earth asks Java for the time, Snow Mountain the C library. */
    private static void setTimeZone(int minutesEast) {
        int offset = minutesEast > DAY / 2 ? minutesEast - DAY : minutesEast;
        String hours = String.format(Locale.ROOT, "%02d:%02d", Math.abs(offset) / 60, Math.abs(offset) % 60);
        TimeZone.setDefault(TimeZone.getTimeZone("GMT" + (offset < 0 ? "-" : "+") + hours));
        try {
            Os.setenv("TZ", "GMT" + (offset < 0 ? "+" : "-") + hours, true); // here it counts to the west
        } catch (ErrnoException e) {
            Log.w("SuperWallpaperShim", "Snow Mountain keeps the time of the phone", e);
        }
    }

    /** The converter taught Saturn and Mars this command: the time of day, where 65536 is a whole day. */
    private static void tellUnity(int time) {
        String name = app.getPackageName();
        if (!name.endsWith(".saturn") && !name.endsWith(".mars")) return;
        if (Animations.sendToActive("Speed_" + time * 65_536 / DAY)) toldUnity = time;
    }

    /** The Moon has only one look, so it gets less light at night. Its landing places are loaded when they are needed. */
    private static void lightMoon(float light) {
        try {
            WallpaperInfo active = Restarter.activeWallpaper(app);
            WallpaperService wallpaper = active == null ? null : UnlockNotifier.running(Class.forName(WallpaperFactory.classOf(active)));
            Object moon = wallpaper == null ? null : Preview.valueOf("com.miui.mrengine.MoonMrePlayer", wallpaper);
            if (moon == null) return;
            light(valueOf(moon, "materialInstance"), light);
            for (Object place : (Object[]) valueOf(moon, "partMaterials")) light(place, light);
        } catch (ReflectiveOperationException e) {
            Log.w("SuperWallpaperShim", "The Moon keeps its light at night", e);
        }
    }

    private static Object valueOf(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void light(Object material, float light) throws ReflectiveOperationException {
        if (material != null) material.getClass().getMethod("setParameter", String.class, float.class).invoke(material, "dark", light);
    }
}
