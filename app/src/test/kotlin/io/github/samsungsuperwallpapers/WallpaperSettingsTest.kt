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

package io.github.samsungsuperwallpapers

import android.app.Application
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WallpaperSettingsTest {
    private val settings = WallpaperSettings(getApplicationContext<Application>())

    @Test fun `the brightness belongs to one wallpaper`() {
        settings.setBrightness(SuperWallpaper.EARTH, Brightness(aod = 200, home = 80))
        assertEquals(Brightness(aod = 200, home = 80), settings.brightness(SuperWallpaper.EARTH))
        assertEquals("as the maker made it", Brightness(100, 100, 100), settings.brightness(SuperWallpaper.GEOMETRY))

        settings.setBrightness(SuperWallpaper.EARTH, Brightness())
        assertEquals(Brightness(), settings.brightness(SuperWallpaper.EARTH))
    }
}
