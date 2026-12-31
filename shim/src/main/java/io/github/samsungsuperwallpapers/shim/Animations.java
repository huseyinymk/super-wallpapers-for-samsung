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

import android.animation.ValueAnimator;
import android.app.Application;
import android.app.KeyguardManager;
import android.app.WallpaperInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.wallpaper.WallpaperService;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * Moves the wallpaper from scene to scene as the user wants: always, never, or as Android's own animations do.
 *
 * Meizu's wallpapers use Android's animators, which obey a factor of the process. Xiaomi's need another way: for every
 * scene they have a second command that goes there at once.
 */
final class Animations {
    private static final int OFF = 1;
    private static final int SAME_AS_ANDROID = 2;
    /** Android sets its own factor when the first window opens and whenever the setting changes. */
    private static final long AFTER_ANDROID = 1_000;
    /**
     * The wallpaper sends its own command up to 300 ms after the event. Unity's wallpapers only jump before that, and
     * the others move after it, so they have to jump again.
     */
    private static final long[] AFTER_EVENT = {50, 120, 320, 600};
    private static final Object JUMPS = new Object();

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Application app;
    private static float factor = 1;

    private Animations() {}

    static void install(Application application) {
        app = application;
        ContentObserver observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                load();
            }
        };
        Bridge.onChoice(app, handler, Animations::load);
        app.getContentResolver().registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer);
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                jumpTo("ForceLand");
            }
        }, new IntentFilter(Intent.ACTION_USER_PRESENT));
        load();
    }

    static boolean areOff() {
        return factor == 0;
    }

    /** The wallpaper goes to sleep or wakes up. */
    static void onScreenChange() {
        if (app == null) return;
        setFactor(); // as Earth and Moon did it themselves, before every scene
        boolean isLocked = app.getSystemService(KeyguardManager.class).isKeyguardLocked();
        jumpTo(!app.getSystemService(PowerManager.class).isInteractive() ? "ForceAOD" : isLocked ? "ForceLock" : "ForceLand");
    }

    private static void load() {
        Bundle choices = Bridge.choices(app.getContentResolver());
        int mode = choices == null ? 0 : choices.getInt("animations");
        factor = mode == OFF ? 0 : mode != SAME_AS_ANDROID ? 1
                : Settings.Global.getFloat(app.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1);
        setFactor();
        handler.postDelayed(Animations::setFactor, AFTER_ANDROID);
    }

    private static void setFactor() {
        try {
            ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, speed(app.getPackageName(), factor));
        } catch (ReflectiveOperationException e) {
            Log.w("SuperWallpaperShim", "The wallpaper will move as Android's animations do", e);
        }
    }

    /**
     * Earth and Moon use Android's animators too, but are made for the normal speed. They set it themselves, which
     * Android refuses to apps made for Android 10 or newer. For them, only the commands skip a scene.
     */
    static float speed(String packageName, float chosen) {
        return packageName.endsWith(".earth") || packageName.endsWith(".moon") ? 1 : chosen;
    }

    private static void jumpTo(String command) {
        handler.removeCallbacksAndMessages(JUMPS); // the phone may already be on its way to the next scene
        if (factor != 0) return;
        sendToActive(command);
        for (long delay : AFTER_EVENT) handler.postDelayed(() -> sendToActive(command), JUMPS, delay);
    }

    /** Sends a command to the wallpaper in use, and returns whether there is one that knows commands. */
    static boolean sendToActive(String command) {
        WallpaperInfo active = Restarter.activeWallpaper(app);
        if (active == null) return false;
        try {
            return send(Class.forName(WallpaperFactory.classOf(active)), command);
        } catch (ReflectiveOperationException | LinkageError e) {
            return false; // one of Meizu's
        }
    }

    /** Xiaomi's services have a method for this, which is called after their engine. Snow Mountain's has no clear name. */
    static boolean send(Class<?> service, String command) throws ReflectiveOperationException {
        WallpaperService wallpaper = UnlockNotifier.running(service);
        if (wallpaper == null) return false;
        for (Class<?> type = service; type != WallpaperService.class; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (!method.getName().equals("sendUnityMessage") && !method.getName().equals("sendFilamentMessage")) continue;
                method.setAccessible(true);
                method.invoke(wallpaper, command);
                return true;
            }
        }
        Class.forName("com.xiaomi.utils.JNIUtils").getMethod("nSendMessage", String.class)
                .invoke(null, command.equals("ForceLock") ? "ForceLOCK" : command.equals("AOD") ? "AOD_1" : command);
        return true;
    }
}
