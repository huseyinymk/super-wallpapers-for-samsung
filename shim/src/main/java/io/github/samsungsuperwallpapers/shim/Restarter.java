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
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Gives the wallpaper a fresh process after a preview ran in the same one.
 *
 * Xiaomi previews a wallpaper in a separate process. Other phones preview and run it in one, and the
 * wallpaper code cannot cope: an applied wallpaper misses its start-up messages, and one whose preview was
 * cancelled ignores every later event. Android starts a wallpaper again as soon as its process ends.
 */
final class Restarter extends BroadcastReceiver {
    /** Android drops the wallpaper when one ends twice within 10 seconds, even if those were two different ones. */
    private static final long MIN_DISTANCE = 11_000;
    private static final long SETTLE_TIME = 1_500;
    /** How long before the check a healthy wallpaper may have reacted to the screen going off. */
    private static final long REACTION_TIME = 5_000;

    private static volatile long lastReaction;

    private Restarter() {}

    static void install(Application app) {
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_WALLPAPER_CHANGED);
        app.registerReceiver(new Restarter(), filter);
    }

    /** A wallpaper that handles the screen going off asks whether the AOD is on. */
    static void onAodQuestion() {
        lastReaction = SystemClock.uptimeMillis();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_WALLPAPER_CHANGED.equals(intent.getAction())) {
            restart(context);
            return;
        }
        long screenOff = SystemClock.uptimeMillis();
        later(context, () -> lastReaction < screenOff - REACTION_TIME, SETTLE_TIME);
    }

    static void restart(Context context) {
        later(context, () -> true, SETTLE_TIME);
    }

    /** Ends the process after [delay] or as soon as that is safe, if it is still needed then. */
    private static void later(Context context, BooleanSupplier needed, long delay) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!needed.getAsBoolean() || activeWallpaper(context) == null) return;
            // The app remembers when one of its wallpapers did this. Without the app only the age of this process is
            // known. The question starts the app, so it is not asked before this is needed.
            ContentResolver resolver = context.getContentResolver();
            Bundle choices = Bridge.choices(resolver);
            long wait = untilSafe(SystemClock.uptimeMillis(), choices == null ? Process.getStartUptimeMillis() : choices.getLong("restarted_at"));
            if (wait > 0) {
                later(context, needed, wait);
                return;
            }
            if (choices != null) resolver.call(Bridge.PROVIDER, "restarting", null, null);
            Process.killProcess(Process.myPid());
        }, delay);
    }

    static long untilSafe(long now, long last) {
        return now < last ? 0 : Math.max(0, MIN_DISTANCE - (now - last)); // the phone itself may have been restarted in between
    }

    /** This app's wallpaper if it is on the home or lock screen right now, otherwise null. */
    static WallpaperInfo activeWallpaper(Context context) {
        List<WallpaperInfo> active = activeWallpapers(context);
        return active.isEmpty() ? null : active.get(0);
    }

    /** This app's wallpapers on the home and lock screen; a package can have several. */
    static List<WallpaperInfo> activeWallpapers(Context context) {
        WallpaperManager manager = WallpaperManager.getInstance(context);
        List<WallpaperInfo> active = new ArrayList<>();
        active.add(manager.getWallpaperInfo());
        if (Build.VERSION.SDK_INT >= 34) active.add(manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK));
        active.removeIf(info -> info == null || !info.getPackageName().equals(context.getPackageName()));
        return active;
    }
}
