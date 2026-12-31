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
import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class BridgeTest {
    private val resolver = getApplicationContext<Application>().contentResolver

    /** Meizu's own value is the middle of a screen that is 1080 pixels wide. */
    @Test @Config(qualifiers = "w360dp-h780dp-640dpi") // 1440 pixels
    fun `Meizu's AOD scene is centred on every screen`() {
        assertEquals("432|432|1008|1008", Bridge.get(resolver, "alive_wallpaper_position"))
    }

    @Test fun `other settings come from the phone`() = assertNull(Bridge.get(resolver, "screen_brightness"))

    /** A wallpaper stays when the user uninstalls the app. The exception stopped the shim half-way, and Saturn crashed. */
    @Test @Config(shadows = [WithoutApp::class])
    fun `a wallpaper starts without the app`() =
        Bridge.onChoice(getApplicationContext(), Handler(Looper.getMainLooper())) {}

    @Implements(ContentResolver::class)
    class WithoutApp : ShadowContentResolver() {
        @Implementation
        public override fun registerContentObserver(uri: Uri?, notifyForDescendants: Boolean, observer: ContentObserver?): Unit =
            throw SecurityException("Failed to find provider")
    }
}
