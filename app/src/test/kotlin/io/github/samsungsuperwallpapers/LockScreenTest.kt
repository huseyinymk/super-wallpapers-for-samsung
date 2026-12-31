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
import android.app.WallpaperInfo
import android.app.WallpaperManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers.setStaticField

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [LockScreenTest.Wallpapers::class])
class LockScreenTest {
    private fun clearedWith(lockScreenPicture: Int, android: Int): List<Int> {
        val real = Build.VERSION.SDK_INT
        cleared.clear()
        picture = lockScreenPicture
        setStaticField(Build.VERSION::class.java, "SDK_INT", android)
        try {
            runBlocking { LockScreen.restore(WallpaperManager.getInstance(getApplicationContext<Application>())) }
        } finally {
            setStaticField(Build.VERSION::class.java, "SDK_INT", real)
        }
        return cleared.toList()
    }

    @Test fun `a lock screen without a picture gets the default one`() {
        assertEquals(listOf(WallpaperManager.FLAG_LOCK), clearedWith(lockScreenPicture = 0, android = 31))
        assertEquals(listOf(WallpaperManager.FLAG_LOCK), clearedWith(lockScreenPicture = -1, android = 31))
    }

    @Test fun `the user's own lock screen picture stays`() = assertEquals(emptyList<Int>(), clearedWith(lockScreenPicture = 12, android = 31))

    @Test fun `newer versions of Android do it by themselves`() = assertEquals(emptyList<Int>(), clearedWith(lockScreenPicture = -1, android = 34))

    @Implements(WallpaperManager::class)
    class Wallpapers {
        @Implementation fun getWallpaperId(which: Int) = if (which == WallpaperManager.FLAG_LOCK) picture else 1
        @Implementation fun getWallpaperInfo(): WallpaperInfo? = null
        @Implementation fun clear(which: Int) {
            cleared += which
        }
    }

    private companion object {
        var picture = 0
        val cleared = mutableListOf<Int>()
    }
}
