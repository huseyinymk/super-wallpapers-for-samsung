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
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.service.wallpaper.WallpaperService;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Tells the wallpaper that the phone was unlocked, which starts its lock screen -> home screen animation.
 *
 * The wallpapers wait for a system command for this: by themselves from Android 14 on, and from Android 12 on because the
 * converter wants it. Android 12 and 13 do not have that command, and Android 16 sends it only to apps with a permission
 * reserved for the system. Every app gets the unlock broadcast.
 */
final class UnlockNotifier extends BroadcastReceiver {
    private static final String KEYGUARD_GOING_AWAY = "android.wallpaper.keyguardgoingaway";

    private UnlockNotifier() {}

    static void install(Application app) {
        if (isNeeded(Build.VERSION.SDK_INT)) {
            app.registerReceiver(new UnlockNotifier(), new IntentFilter(Intent.ACTION_USER_PRESENT));
        }
    }

    static boolean isNeeded(int android) {
        return android > 30 && android < 34 || android >= 36;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        WallpaperInfo active = Restarter.activeWallpaper(context);
        if (active == null) return;
        try {
            notifyEngine(Class.forName(WallpaperFactory.classOf(active)));
        } catch (ReflectiveOperationException | LinkageError e) {
            Log.w("SuperWallpaperShim", "The wallpaper cannot show its home screen scene", e);
        }
    }

    static void notifyEngine(Class<?> service) throws IllegalAccessException {
        WallpaperService.Engine engine = engine(service);
        if (engine != null) engine.onCommand(KEYGUARD_GOING_AWAY, 0, 0, 0, null, false);
    }

    /** Xiaomi's service classes keep the running wallpaper in a static field, and its engine in another field. */
    static WallpaperService.Engine engine(Class<?> service) throws IllegalAccessException {
        for (Class<?> type = service; type != WallpaperService.class; type = type.getSuperclass()) {
            Object wallpaper = fieldValue(type, null, WallpaperService.class);
            if (wallpaper != null) return (WallpaperService.Engine) fieldValue(type, wallpaper, WallpaperService.Engine.class);
        }
        return null;
    }

    /** The class of the service an engine belongs to; engines are its inner classes. */
    static Class<?> serviceOf(WallpaperService.Engine engine) throws IllegalAccessException {
        for (Class<?> type = engine.getClass(); type != null; type = type.getSuperclass()) {
            Object service = fieldValue(type, engine, WallpaperService.class);
            if (service != null) return service.getClass();
        }
        throw new IllegalAccessException("An engine without a service");
    }

    static WallpaperService running(Class<?> service) throws IllegalAccessException {
        for (Class<?> type = service; type != WallpaperService.class; type = type.getSuperclass()) {
            Object wallpaper = fieldValue(type, null, WallpaperService.class);
            if (wallpaper != null) return (WallpaperService) wallpaper;
        }
        return null;
    }

    /** The value of the field of this kind; a static field when there is no owner. Some wallpapers have obfuscated names. */
    static Object fieldValue(Class<?> type, Object owner, Class<?> kind) throws IllegalAccessException {
        for (Field field : type.getDeclaredFields()) {
            if (kind.isAssignableFrom(field.getType()) && Modifier.isStatic(field.getModifiers()) == (owner == null)) {
                field.setAccessible(true);
                return field.get(owner);
            }
        }
        return null;
    }
}
