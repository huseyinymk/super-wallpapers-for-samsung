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
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Draws the wallpaper with as many pixels and frames as the phone's display shows, or fewer if the user wants that.
 *
 * The converter lifts the limits of the makers, so a wallpaper starts that way. Here it also follows when the user
 * chooses another resolution for the phone, or a limit in the Super Wallpapers for Samsung app.
 */
final class Quality {
    /** A wallpaper needs a moment to start, and first reacts by itself to a change of the display. */
    private static final long AFTER_WALLPAPER = 1_000;
    /** More than Samsung's displays show. */
    private static final int NO_LIMIT = 240;
    /** In nanoseconds. Frames do not come at exactly the same distance. */
    private static final long SECOND = 1_000_000_000;
    private static final long EARLY = 3_000_000;

    private static final String GEOMETRY = ".geometry";

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static final Runnable apply = Quality::apply;
    private static Application app;
    /** The greatest width in pixels and the greatest frames per second; 0 is no limit. */
    private static int resolution;
    private static int refreshRate;
    /** Unity only asks for the width of the display when it starts. */
    private static int unityWidth;
    private static float unityScale = 1;
    private static int unityRefreshRate;
    private static long lastFrame;

    private Quality() {}

    static void install(Application application) {
        app = application;
        unityWidth = width(phone());
        Bridge.onChoice(app, handler, () -> {
            load();
            apply();
        });
        app.getSystemService(DisplayManager.class).registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayChanged(int display) {
                applySoon();
            }

            @Override
            public void onDisplayAdded(int display) {}

            @Override
            public void onDisplayRemoved(int display) {}
        }, handler);
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                applySoon(); // another wallpaper of the same package
            }
        }, new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        load();
        applySoon();
    }

    private static void load() {
        Bundle choices = Bridge.choices(app.getContentResolver());
        resolution = choices == null ? 0 : choices.getInt("resolution");
        refreshRate = choices == null ? 0 : choices.getInt("refresh_rate");
    }

    private static void applySoon() {
        handler.removeCallbacks(apply);
        handler.postDelayed(apply, AFTER_WALLPAPER);
    }

    private static Point phone() {
        Point size = new Point();
        app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size);
        return size;
    }

    /** All wallpapers draw upright, on a screen that lies on its side too. */
    private static int width(Point phone) {
        return Math.min(phone.x, phone.y);
    }

    static int framesPerSecond() {
        return refreshRate == 0 ? NO_LIMIT : refreshRate;
    }

    /** Whether the frame that could be drawn now comes too early for the limit. If not, it is drawn. */
    static boolean skipsFrame() {
        return refreshRate != 0 && skipsFrame(System.nanoTime());
    }

    static boolean skipsFrame(long now) {
        if (now - lastFrame < SECOND / framesPerSecond() - EARLY) return true;
        lastFrame = now;
        return false;
    }

    private static void apply() {
        Point phone = phone();
        Point size = limit(phone, resolution);
        try {
            boolean isUnity = scaleUnity(size.x / (float) unityWidth);
            if (isUnity && refreshRate != unityRefreshRate) {
                // Geometry only knows the command the converter taught it.
                String command = app.getPackageName().endsWith(GEOMETRY) ? "Speed_" : "Refresh_";
                if (Animations.sendToActive(command + framesPerSecond())) unityRefreshRate = refreshRate;
            }
            for (WallpaperService.Engine engine : engines(app)) {
                SurfaceHolder holder = engine.getSurfaceHolder();
                if (!isUnity) holder.setFixedSize(size.x, size.y);
                limitMeizu(engine);
                // Where Android listens to this, the display can slow down too.
                Surface surface = holder.getSurface();
                if (surface.isValid()) surface.setFrameRate(refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("SuperWallpaperShim", "The wallpaper keeps its own resolution and refresh rate", e);
        }
    }

    /** The size of the phone's display, upright, or that size reduced to a width. */
    static Point limit(Point phone, int width) {
        float scale = width == 0 ? 1 : Math.min(1, width / (float) width(phone));
        return new Point(Math.round(width(phone) * scale), Math.round(Math.max(phone.x, phone.y) * scale));
    }

    /** Unity's wallpapers do not care about the size of the surface. They scale by a command. */
    private static boolean scaleUnity(float scale) throws ReflectiveOperationException {
        try {
            Class.forName("com.unity3d.player.UnityPlayer");
        } catch (ClassNotFoundException e) {
            return false;
        }
        WallpaperInfo active = Restarter.activeWallpaper(app);
        if (active == null || scale == unityScale) return true;
        Class<?> service = Class.forName(WallpaperFactory.classOf(active));
        WallpaperService wallpaper = UnlockNotifier.running(service);
        if (wallpaper == null) return true;
        // They repeat the command from this field when the phone's resolution changes.
        Field field = Class.forName("com.miui.miwallpaper.basesuperwallpaper.SuperWallpaper").getDeclaredField("mResScale");
        field.setAccessible(true);
        field.setFloat(wallpaper, scale);
        Animations.send(service, "ResScale_" + scale);
        // Geometry does not know it. The converter taught it this one instead.
        if (app.getPackageName().endsWith(GEOMETRY)) Animations.send(service, "Speed_" + Math.round(1024 * scale));
        unityScale = scale;
        return true;
    }

    /** Meizu's engines have a clock for their frames with a limit. */
    private static void limitMeizu(WallpaperService.Engine engine) throws ReflectiveOperationException {
        Object clock = Preview.valueOf("com.meizu.flyme.sdkstage.wallpaper.i", engine);
        if (clock == null) return;
        Field limit = clock.getClass().getDeclaredField("d");
        limit.setAccessible(true);
        limit.setInt(clock, framesPerSecond());
    }

    /**
     * What draws in this process. Both makers register receivers: Meizu's know their engine, Xiaomi's know their
     * service, which has its engine in a field.
     */
    static Set<WallpaperService.Engine> engines(Application app) throws ReflectiveOperationException {
        Set<WallpaperService.Engine> engines = new HashSet<>();
        Object apk = Application.class.getField("mLoadedApk").get(app);
        Field receivers = apk.getClass().getDeclaredField("mReceivers");
        receivers.setAccessible(true);
        for (Object ofContext : ((Map<?, ?>) receivers.get(apk)).values()) {
            for (Object receiver : ((Map<?, ?>) ofContext).keySet()) {
                engines.add((WallpaperService.Engine) UnlockNotifier.fieldValue(receiver.getClass(), receiver, WallpaperService.Engine.class));
                Object service = UnlockNotifier.fieldValue(receiver.getClass(), receiver, WallpaperService.class);
                if (service != null) engines.add(UnlockNotifier.engine(service.getClass()));
            }
        }
        engines.remove(null);
        return engines;
    }
}
