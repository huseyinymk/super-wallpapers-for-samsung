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
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Shows every scene in turn on the preview screen of the phone, which belongs to Android: always-on display, lock
 * screen, home screen, and again. Without this the wallpaper would stay in its first scene there.
 */
final class Preview {
    private static final String[] XIAOMI = {"Lock", "Desk", "AOD"};
    private static final String[] XIAOMI_AT_ONCE = {"ForceLock", "ForceLand", "ForceAOD"};
    private static final String[] MEIZU = {"keyguard", "to_launcher", "aod"};
    private static final int[] SCENES = {Brightness.LOCK, Brightness.HOME, Brightness.AOD};
    /** Long enough for the movement and a look at the scene. */
    private static final long SCENE = 3_500;

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Application app;
    private static boolean isRunning;
    private static int next;

    private Preview() {}

    static void install(Application application) {
        app = application;
        onQuestion();
    }

    /** A wallpaper that starts asks for some settings. That is the moment to see whether it is a preview. */
    static void onQuestion() {
        if (app == null || isRunning) return;
        isRunning = true;
        next = 0;
        handler.postDelayed(Preview::showNext, SCENE);
    }

    private static void showNext() {
        try {
            for (WallpaperService.Engine engine : Quality.engines(app)) {
                if (!engine.isPreview() || !engine.getSurfaceHolder().getSurface().isValid()) continue;
                if (engine.isVisible()) show(engine, next++ % 3); // may ask for settings again
                handler.postDelayed(Preview::showNext, SCENE);
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("SuperWallpaperShim", "The preview shows only one scene", e);
        }
        isRunning = false;
        if (next > 0) Brightness.onScreenChange(); // the wallpaper in use may draw in the same process
    }

    private static void show(WallpaperService.Engine engine, int scene) throws ReflectiveOperationException {
        Brightness.show(SCENES[scene]);
        Object renderer = valueOf("com.meizu.flyme.sdkstage.wallpaper.h", engine);
        if (renderer == null) {
            Animations.send(UnlockNotifier.serviceOf(engine), (Animations.areOff() ? XIAOMI_AT_ONCE : XIAOMI)[scene]);
            return;
        }
        Object scenes = valueOf("f2.c", renderer);
        for (Method method : scenes.getClass().getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            // go(scene, even if the phone is not in that state)
            if (parameters.length == 2 && parameters[0] == String.class && parameters[1] == boolean.class) {
                method.setAccessible(true);
                method.invoke(scenes, MEIZU[scene], true);
                return;
            }
        }
    }

    /**
     * The value of the field with this type, or null without such a field. The converter accepts only one version of
     * Meizu's app, so its names are known.
     */
    static Object valueOf(String fieldType, Object owner) throws IllegalAccessException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.getType().getName().equals(fieldType)) continue;
                field.setAccessible(true);
                return field.get(owner);
            }
        }
        return null;
    }
}
