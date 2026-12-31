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

package io.github.samsungsuperwallpapers.shim

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.SurfaceTexture
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers.getField
import org.robolectric.util.ReflectionHelpers.getStaticField
import org.robolectric.util.ReflectionHelpers.setStaticField
import java.lang.reflect.Proxy
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class PreviewTest {
    /** Shaped like Xiaomi's classes, and shown on Android's preview screen. */
    class Wallpaper : WallpaperService() {
        val commands = mutableListOf<String>()

        override fun onCreateEngine() = PreviewEngine()

        @Suppress("unused") fun sendUnityMessage(command: String) {
            commands += command
        }

        inner class PreviewEngine : Engine() {
            private val surface = object : Surface(SurfaceTexture(0)) {
                override fun isValid() = true
            }

            override fun isPreview() = true
            override fun isVisible() = true
            override fun getSurfaceHolder() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SurfaceHolder::class.java)) { _, _, _ -> surface } as SurfaceHolder
        }

        /** Android's list of receivers leads to the engine. */
        class Receiver(@Suppress("unused") private val engine: Engine) : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = Unit
        }

        companion object {
            @JvmField var current: Wallpaper? = null
        }
    }

    private val brightness get() = getStaticField<Float>(Brightness::class.java, "wanted")

    @Test fun `the preview shows every scene, and then the wallpaper in use has its own light again`() {
        val app = getApplicationContext<Application>()
        Brightness.install(app)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        val levels = getStaticField<FloatArray>(Brightness::class.java, "levels")
        listOf(0.2f, 0.4f, 0.6f).toFloatArray().copyInto(levels) // always-on display, lock screen, home screen
        Brightness.onScreenChange()
        val inUse = brightness

        val wallpaper = Robolectric.buildService(Wallpaper::class.java).get()
        Wallpaper.current = wallpaper
        val receivers = getField<MutableMap<Context, Map<BroadcastReceiver, Any?>>>(getField(app, "mLoadedApk"), "mReceivers")
        receivers[wallpaper] = android.util.ArrayMap<BroadcastReceiver, Any?>().apply { put(Wallpaper.Receiver(wallpaper.onCreateEngine()), null) }
        try {
            setStaticField(Preview::class.java, "isRunning", false) // of another test
            Preview.install(app)
            val seen = List(4) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3_500))
                brightness
            }
            assertEquals(listOf("Lock", "Desk", "AOD", "Lock"), wallpaper.commands)
            assertEquals(listOf(0.4f, 0.6f, 0.2f, 0.4f), seen)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(7_000)) // on to the always-on display
        } finally {
            receivers.remove(wallpaper) // the user leaves the preview
        }
        assertEquals(0.2f, brightness)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3_500))
        assertEquals(inUse, brightness)
        levels.fill(1f)
    }
}
