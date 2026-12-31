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
import android.content.pm.PackageInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import io.github.samsungsuperwallpapers.converter.WallpaperConverter
import io.github.samsungsuperwallpapers.xposed.AodModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BrightnessTest {
    @Test fun `One UI's dark layer is gone for a wallpaper with Samsung's name`() = assertEquals(1f, Brightness.onAod(1, false), 0f)

    /** The layer leaves 40 % of the light. */
    @Test fun `Meizu's wallpapers shine through the dark layer`() = assertEquals(1f, 0.4f * Brightness.onAod(1, true), 0.001f)

    @Test fun `One UI's own switch still hides the wallpaper`() {
        assertEquals(0f, Brightness.onAod(0, false), 0f)
        assertEquals(0f, Brightness.onAod(0, true), 0f)
    }

    @Test fun `a phone without that switch has no layer to make up for`() {
        assertEquals(1f, Brightness.onAod(-1, false), 0f)
        assertEquals(1f, Brightness.onAod(-1, true), 0f)
    }

    /** One UI 6.1 and 7 cover every wallpaper, newer ones only those without Samsung's name. */
    @Test fun `the layer depends on the One UI version and the name`() {
        for (android in listOf(34, 35)) assertTrue(Brightness.hasLayer(android, "x.saturn"))
        assertFalse(Brightness.hasLayer(36, "x.saturn"))
        for (android in listOf(34, 35, 36)) assertTrue(Brightness.hasLayer(android, "x.flyme"))
    }

    /** There the setting does not exist, but the wallpaper is behind the layer all the same. */
    @Test fun `with the root module and Samsung's way the wallpaper is shown`() {
        val app = getApplicationContext<Application>()
        assertEquals(-1, Brightness.shown(app))
        shadowOf(app.packageManager).installPackage(
            PackageInfo().apply {
                packageName = app.packageName
                requestedPermissions = arrayOf(AodModule.SAMSUNGS_WAY)
                requestedPermissionsFlags = intArrayOf(PackageInfo.REQUESTED_PERMISSION_GRANTED)
            },
        )
        assertEquals(1, Brightness.shown(app))
        Settings.System.putInt(app.contentResolver, "aod_show_lockscreen_wallpaper", 0)
        assertEquals("the user's choice counts", 0, Brightness.shown(app))
    }

    @Test fun `the converter and the shim use the same name`() = assertEquals(WallpaperConverter.AOD_SERVICE, WallpaperFactory.AOD_SERVICE)
}
