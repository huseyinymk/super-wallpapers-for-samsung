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

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;

import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/** Runs the shim's `Brightness` on the graphics chip of a phone and looks at the result. Started by check_brightness.py. */
public class BrightnessCheck {
    private static final int EGL_GL_COLORSPACE = 0x309D;
    private static final int SRGB = 0x3089;
    private static final int LINEAR = 0x308A;
    private static final int EGL_COLOR_COMPONENT_TYPE = 0x3339;
    private static final int FLOAT = 0x333B;
    private static final int[] COLOR = {200, 100, 50};

    private static final EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    private static boolean isGood = true;

    public static void main(String[] arguments) throws Exception {
        eglInitialize(display, new int[1], 0, new int[1], 0);
        check("numbers", 8, 8, LINEAR);
        check("light", 8, 8, SRGB);
        check("light without alpha", 8, 0, SRGB);
        checkTextures();
        System.out.println(isGood ? "ALL GOOD" : "FAILED");
        System.exit(0);
    }

    /** Too bright colours once became grey or white, because each of red, green and blue was cut off by itself. */
    private static void check(String surface, int bits, int alpha, int space) throws Exception {
        if (!open(bits, alpha, space)) {
            System.out.println("skipped, this phone has no such surface: " + surface);
            return;
        }
        for (float level : new float[] {0.5f, 1, 1.2f, 2, 3}) {
            int[] before = draw(1);
            int[] after = draw(level);
            // The strongest of the three may not become more than 255, and the others keep their distance to it.
            double factor = Math.min(level, 255.0 / before[0]);
            if (space == SRGB) factor = 0; // the curve of these surfaces: only the order of the colours is known
            boolean isRight = after[0] > after[1] + 20 && after[1] > after[2] + 10;
            for (int i = 0; i < 3 && factor > 0; i++) isRight &= Math.abs(after[i] - before[i] * factor) <= 3;
            isRight &= level < 1 ? after[0] < before[0] - 20 : level == 1 ? after[0] == before[0] : after[0] > before[0] + 20;
            report(isRight, surface + " at " + level + ": " + text(before) + " -> " + text(after));
        }
    }

    /** When the phone refused to copy the picture, every frame once left another texture behind. */
    private static void checkTextures() throws Exception {
        if (!open(16, 16, 0)) {
            System.out.println("skipped, this phone has no surface that cannot be copied");
            return;
        }
        draw(2);
        int before = textures();
        for (int frame = 0; frame < 50; frame++) draw(2);
        report(textures() == before, "textures after 1 and 51 refused copies: " + before + " and " + textures());
    }

    private static int textures() {
        int count = 0;
        for (int name = 1; name < 2_000; name++) if (glIsTexture(name)) count++;
        return count;
    }

    private static boolean open(int bits, int alpha, int space) {
        int[] wanted = {EGL_RED_SIZE, bits, EGL_GREEN_SIZE, bits, EGL_BLUE_SIZE, bits, EGL_ALPHA_SIZE, alpha, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                EGL_RENDERABLE_TYPE, 0x40, bits == 16 ? EGL_COLOR_COMPONENT_TYPE : EGL_NONE, FLOAT, EGL_NONE};
        EGLConfig[] configs = new EGLConfig[100];
        int[] count = new int[1];
        eglChooseConfig(display, wanted, 0, configs, 0, configs.length, count, 0);
        for (int i = 0; i < count[0]; i++) {
            int[] value = new int[1];
            eglGetConfigAttrib(display, configs[i], EGL_ALPHA_SIZE, value, 0);
            if (value[0] != alpha) continue;
            int[] size = {EGL_WIDTH, 16, EGL_HEIGHT, 16, space == 0 ? EGL_NONE : EGL_GL_COLORSPACE, space, EGL_NONE};
            EGLSurface surface = eglCreatePbufferSurface(display, configs[i], size, 0);
            EGLContext context = eglCreateContext(display, configs[i], EGL_NO_CONTEXT, new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
            if (eglMakeCurrent(display, surface, surface, context)) return true;
        }
        eglGetError();
        return false;
    }

    private static int[] draw(float level) throws Exception {
        glClearColor(COLOR[0] / 255f, COLOR[1] / 255f, COLOR[2] / 255f, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        Class<?> brightness = Class.forName("io.github.samsungsuperwallpapers.shim.Brightness");
        set(brightness, null, "wanted", level);
        Field ofThread = brightness.getDeclaredField("ofThread");
        ofThread.setAccessible(true);
        set(brightness, ((ThreadLocal<?>) ofThread.get(null)).get(), "level", level); // without the slow change between scenes
        brightness.getMethod("draw").invoke(null);
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        glReadPixels(8, 8, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        glGetError(); // a float surface cannot be read like this
        return new int[] {pixel.get(0) & 255, pixel.get(1) & 255, pixel.get(2) & 255};
    }

    private static void set(Class<?> type, Object owner, String name, float value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.setFloat(owner, value);
    }

    private static String text(int[] color) {
        return color[0] + "/" + color[1] + "/" + color[2];
    }

    private static void report(boolean isRight, String what) {
        isGood &= isRight;
        System.out.println((isRight ? "good  " : "WRONG ") + what);
    }
}
