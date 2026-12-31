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
import android.app.WallpaperInfo
import android.app.WallpaperManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowProcess
import org.robolectric.util.ReflectionHelpers.setField
import org.robolectric.util.ReflectionHelpers.setStaticField
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [RestarterTest.Wallpapers::class])
class RestarterTest {
    private val app = getApplicationContext<Application>()
    private val wasRestarted get() = ShadowProcess.wasKilled(Process.myPid())

    /** The app of this project, as a wallpaper sees it. */
    private class App : ContentProvider() {
        val calls = mutableListOf<String>()
        var restartedAt = 0L

        override fun onCreate() = true
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            calls += method
            if (method == "restarting") restartedAt = SystemClock.uptimeMillis()
            return Bundle().apply { putLong("restarted_at", restartedAt) }
        }

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
        override fun getType(uri: Uri) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val provider = App()

    @Before fun setUp() {
        ShadowContentResolver.registerProviderInternal(Bridge.PROVIDER.authority, provider)
        Bridge.choices(app.contentResolver) // the shim starts, with questions of its own
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        ShadowProcess.clearKilledProcesses()
        provider.calls.clear()
        setStaticField(Restarter::class.java, "lastReaction", 0L) // of another test
        Restarter.install(app)
    }

    private fun send(action: String) {
        app.sendBroadcast(Intent(action))
        ShadowLooper.idleMainLooper()
    }

    /** Every question starts the app, so it once ran whenever the screen went off. */
    @Test fun `a healthy wallpaper leaves the app alone when the screen goes off`() {
        send(Intent.ACTION_SCREEN_OFF)
        Restarter.onAodQuestion()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertEquals(emptyList<String>(), provider.calls)
        assertFalse(wasRestarted)
    }

    @Test fun `a wallpaper that does not react to the screen going off is restarted`() {
        send(Intent.ACTION_SCREEN_OFF)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_400))
        assertFalse(wasRestarted)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue(wasRestarted)
        assertEquals("the app knows about it", SystemClock.uptimeMillis().toDouble(), provider.restartedAt.toDouble(), 200.0)
    }

    @Test fun `a second restart waits until eleven seconds after the first one`() {
        provider.restartedAt = SystemClock.uptimeMillis()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        send(Intent.ACTION_WALLPAPER_CHANGED)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6_900))
        assertFalse(wasRestarted)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue(wasRestarted)
    }

    @Test fun `only a second restart has to wait`() {
        assertEquals("the first one since the phone started", 0, Restarter.untilSafe(500_000, 0))
        assertEquals("another wallpaper four seconds later", 7_000, Restarter.untilSafe(504_000, 500_000))
        assertEquals("long ago", 0, Restarter.untilSafe(600_000, 500_000))
        assertEquals("before the phone was restarted", 0, Restarter.untilSafe(60_000, 500_000))
    }

    /** Our wallpaper is the one in use. */
    @Implements(WallpaperManager::class)
    class Wallpapers {
        @Implementation fun getWallpaperInfo(): WallpaperInfo = Shadow.newInstanceOf(WallpaperInfo::class.java).also { info ->
            val service = ServiceInfo().apply { packageName = getApplicationContext<Application>().packageName }
            setField(info, "mService", ResolveInfo().apply { serviceInfo = service })
        }

        @Implementation fun getWallpaperInfo(which: Int): WallpaperInfo = getWallpaperInfo()
    }
}
