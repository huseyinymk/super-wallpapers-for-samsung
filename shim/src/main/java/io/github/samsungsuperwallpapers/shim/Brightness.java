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

import static android.opengl.GLES30.*;

import android.app.Application;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.opengl.EGL14;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Makes the finished pictures of a wallpaper darker or brighter, with one value for each scene.
 *
 * Nothing in Android does that for an app, and every engine has its own light. But all of them draw with OpenGL and
 * hand over their pictures in the same way: Xiaomi's through `swap.c`, Meizu's through `GLSurfaceViex`.
 */
public final class Brightness {
    static final int AOD = 0;
    static final int LOCK = 1;
    static final int HOME = 2;
    private static final String[] NAMES = {"brightness_aod", "brightness_lock", "brightness_home"};
    /** What One UI's layer leaves of the light. */
    private static final float LAYER = 0.4f;
    /** In nanoseconds, from one scene to the next. */
    private static final float FADE = 500_000_000;

    private static final String VERTICES = "#version 300 es\n"
            + "void main() { gl_Position = vec4(gl_VertexID == 1 ? 3 : -1, gl_VertexID == 2 ? 3 : -1, 0, 1); }";
    /** Darker: one colour for all, which the picture is multiplied with. Brighter: what is too bright keeps its colour. */
    private static final String PIXELS = "#version 300 es\n"
            + "precision highp float; uniform float level; uniform sampler2D picture; out vec4 color; void main() {"
            + " vec3 light = level < 1.0 ? vec3(level) : texelFetch(picture, ivec2(gl_FragCoord.xy), 0).rgb * level;"
            + " color = vec4(light / max(1.0, max(light.r, max(light.g, light.b))), 1); }";
    /** What would keep the layer from covering everything. */
    private static final int[] OBSTACLES = {GL_DEPTH_TEST, GL_STENCIL_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_RASTERIZER_DISCARD};
    private static final int[] BLENDING = {GL_BLEND_SRC_RGB, GL_BLEND_DST_RGB, GL_BLEND_SRC_ALPHA, GL_BLEND_DST_ALPHA,
            GL_BLEND_EQUATION_RGB, GL_BLEND_EQUATION_ALPHA};

    /** Every wallpaper that runs draws in its own thread. */
    private static final ThreadLocal<Brightness> ofThread = ThreadLocal.withInitial(Brightness::new);
    private static Application app;
    private static final float[] levels = {1, 1, 1};
    private static volatile float wanted = 1;

    private float level = wanted;
    private long time;
    private long context;
    private int program;
    private int uniform;
    private int copy;
    private int copyWidth;
    private int copyHeight;

    private Brightness() {}

    static void install(Application application) {
        app = application;
        load();
        Bridge.onChoice(app, new Handler(Looper.getMainLooper()), Brightness::load);
        IntentFilter sceneChanges = new IntentFilter(Intent.ACTION_USER_PRESENT);
        sceneChanges.addAction(Intent.ACTION_SCREEN_OFF);
        sceneChanges.addAction(Intent.ACTION_SCREEN_ON);
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                onScreenChange();
            }
        }, sceneChanges);
        try {
            System.loadLibrary("SSW");
        } catch (UnsatisfiedLinkError e) {
            // Meizu's wallpapers do not need it.
        }
    }

    private static void load() {
        Bundle choices = Bridge.choices(app.getContentResolver());
        for (int scene = 0; scene < NAMES.length; scene++) levels[scene] = choices == null ? 1 : choices.getInt(NAMES[scene], 100) / 100f;
        onScreenChange();
    }

    static void onScreenChange() {
        if (app == null) return;
        if (app.getSystemService(PowerManager.class).isInteractive()) {
            show(app.getSystemService(KeyguardManager.class).isKeyguardLocked() ? LOCK : HOME);
        } else {
            wanted = levels[AOD] * onAod(shown(app), hasLayer(Build.VERSION.SDK_INT, app.getPackageName()));
        }
    }

    static void show(int scene) {
        wanted = levels[scene];
    }

    /**
     * One UI's switch "Show Lock screen wallpaper". A phone without the switch does not show it (-1), unless our root
     * module makes Samsung's own Always On Display do so.
     */
    static int shown(Context context) {
        int shown = Settings.System.getInt(context.getContentResolver(), "aod_show_lockscreen_wallpaper", -1);
        boolean isAdded = context.getPackageManager().checkPermission("aod.samsungsuperwallpapers.SAMSUNGS_WAY", context.getPackageName())
                == PackageManager.PERMISSION_GRANTED;
        return shown == -1 && isAdded ? 1 : shown;
    }

    /**
     * Whether One UI puts its dark layer over the wallpaper. From One UI 8 on, Samsung's name removes it. Meizu's
     * wallpapers share one package, so they cannot have the name.
     */
    static boolean hasLayer(int android, String packageName) {
        return android < Build.VERSION_CODES.BAKLAVA || packageName.endsWith(".flyme");
    }

    /** How much light the Always On Display needs. Samsung's name also removes what One UI's switch does. */
    static float onAod(int shown, boolean hasLayer) {
        return shown == 0 ? 0 : shown > 0 && hasLayer ? 1 / LAYER : 1;
    }

    /** Called with every finished picture, in the thread that drew it. */
    public static void draw() {
        try {
            ofThread.get().change(System.nanoTime());
        } catch (RuntimeException e) {
            Log.w("SuperWallpaperShim", "The wallpaper keeps its own brightness", e);
            wanted = 1;
        }
    }

    private void change(long now) {
        level = approach(level, wanted, (now - time) / FADE);
        time = now;
        if (Math.abs(level - 1) < 0.005f) return;
        long current = EGL14.eglGetCurrentContext().getNativeHandle();
        if (current != context) {
            context = current;
            program = link();
            uniform = glGetUniformLocation(program, "level");
            copy = 0; // gone with the old context
            copyWidth = 0;
        }
        if (program != 0) paint();
    }

    static float approach(float from, float to, float step) {
        return from < to ? Math.min(from + step, to) : Math.max(from - step, to);
    }

    private static int link() {
        int program = glCreateProgram();
        for (int type : new int[] {GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = glCreateShader(type);
            glShaderSource(shader, type == GL_VERTEX_SHADER ? VERTICES : PIXELS);
            glCompileShader(shader);
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        int[] isLinked = new int[1];
        glGetProgramiv(program, GL_LINK_STATUS, isLinked, 0);
        if (isLinked[0] != 0) return program;
        Log.w("SuperWallpaperShim", "The wallpaper keeps its own brightness: " + glGetProgramInfoLog(program));
        return 0;
    }

    /** Covers the picture with one layer, and leaves everything else as the engine knows it. */
    private void paint() {
        int framebuffer = get(GL_DRAW_FRAMEBUFFER_BINDING);
        int before = get(GL_CURRENT_PROGRAM);
        int vertices = get(GL_VERTEX_ARRAY_BINDING);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport, 0);
        boolean[] mask = new boolean[4];
        glGetBooleanv(GL_COLOR_WRITEMASK, mask, 0);
        boolean isBlending = glIsEnabled(GL_BLEND);
        int[] blending = new int[BLENDING.length];
        for (int i = 0; i < blending.length; i++) blending[i] = get(BLENDING[i]);
        boolean[] obstacles = new boolean[OBSTACLES.length];
        for (int i = 0; i < obstacles.length; i++) {
            obstacles[i] = glIsEnabled(OBSTACLES[i]);
            if (obstacles[i]) glDisable(OBSTACLES[i]);
        }

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glUseProgram(program);
        glBindVertexArray(0);
        int[] size = new int[2];
        EGL14.eglQuerySurface(EGL14.eglGetCurrentDisplay(), EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW), EGL14.EGL_WIDTH, size, 0);
        EGL14.eglQuerySurface(EGL14.eglGetCurrentDisplay(), EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW), EGL14.EGL_HEIGHT, size, 1);
        glViewport(0, 0, size[0], size[1]);
        glColorMask(true, true, true, false);
        // Unity's surfaces mix colours as light, the others as numbers.
        int[] encoding = new int[1];
        glGetFramebufferAttachmentParameteriv(GL_DRAW_FRAMEBUFFER, GL_BACK, GL_FRAMEBUFFER_ATTACHMENT_COLOR_ENCODING, encoding, 0);
        boolean isLight = encoding[0] == GL_SRGB;
        glUniform1f(uniform, isLight ? (float) Math.pow(level, 2) : level);
        if (level < 1) {
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFunc(GL_ZERO, GL_SRC_COLOR); // picture * layer
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } else {
            glDisable(GL_BLEND);
            brighten(size[0], size[1], isLight);
        }

        if (isBlending) glEnable(GL_BLEND);
        else glDisable(GL_BLEND);
        glBlendFuncSeparate(blending[0], blending[1], blending[2], blending[3]);
        glBlendEquationSeparate(blending[4], blending[5]);
        for (int i = 0; i < obstacles.length; i++) if (obstacles[i]) glEnable(OBSTACLES[i]);
        glColorMask(mask[0], mask[1], mask[2], mask[3]);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glBindVertexArray(vertices);
        glUseProgram(before);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
    }

    /** Draws a copy of the picture over it, because blending alone would turn bright colours white. */
    private void brighten(int width, int height, boolean isLight) {
        int framebuffer = get(GL_READ_FRAMEBUFFER_BINDING);
        int unit = get(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int texture = get(GL_TEXTURE_BINDING_2D);
        int sampler = get(GL_SAMPLER_BINDING);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        glBindSampler(0, 0);
        glGetError(); // one of the engine's

        if (copy == 0) {
            int[] name = new int[1];
            glGenTextures(1, name, 0);
            copy = name[0];
            glBindTexture(GL_TEXTURE_2D, copy);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        }
        glBindTexture(GL_TEXTURE_2D, copy);
        if (width == copyWidth && height == copyHeight) {
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } else {
            int[] alpha = new int[1];
            glGetFramebufferAttachmentParameteriv(GL_READ_FRAMEBUFFER, GL_BACK, GL_FRAMEBUFFER_ATTACHMENT_ALPHA_SIZE, alpha, 0);
            glCopyTexImage2D(GL_TEXTURE_2D, 0, !isLight ? GL_RGB : alpha[0] == 0 ? GL_SRGB8 : GL_SRGB8_ALPHA8, 0, 0, width, height, 0);
            copyWidth = width;
            copyHeight = height;
        }
        // Without a copy the layer would be black.
        if (glGetError() == GL_NO_ERROR) glDrawArrays(GL_TRIANGLES, 0, 3);
        else copyWidth = 0;

        glBindTexture(GL_TEXTURE_2D, texture);
        glBindSampler(0, sampler);
        glActiveTexture(unit);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
    }

    private static int get(int name) {
        int[] value = new int[1];
        glGetIntegerv(name, value, 0);
        return value[0];
    }
}
