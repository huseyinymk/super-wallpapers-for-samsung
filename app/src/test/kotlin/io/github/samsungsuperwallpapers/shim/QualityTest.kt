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

import android.graphics.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class QualityTest {
    @Test fun `a wallpaper follows the resolution of the phone`() {
        for (phone in listOf(Point(720, 1560), Point(1080, 2340), Point(1440, 3120))) assertEquals(phone, Quality.limit(phone, 0))
        assertEquals("also when it lies on its side", Point(1440, 3120), Quality.limit(Point(3120, 1440), 0))
    }

    @Test fun `the user can choose less, but not more than the phone shows`() {
        assertEquals(Point(1080, 2340), Quality.limit(Point(1440, 3120), 1080))
        assertEquals(Point(720, 1520), Quality.limit(Point(3040, 1440), 720))
        assertEquals(Point(720, 1560), Quality.limit(Point(720, 1560), 1080))
    }

    /** What a limit of [limit] frames per second leaves of [seconds] on a display with [display] of them. */
    private fun drawn(display: Int, limit: Int, seconds: Int): Int {
        ReflectionHelpers.setStaticField(Quality::class.java, "refreshRate", limit)
        ReflectionHelpers.setStaticField(Quality::class.java, "lastFrame", 0L)
        val unevenness = Random(1)
        return (1..display * seconds).count { !Quality.skipsFrame(1_000_000_000L * it / display + unevenness.nextLong(-1_000_000, 1_000_000)) }
    }

    @Test fun `a limit leaves as many frames as it says`() {
        assertEquals(300, drawn(display = 60, limit = 30, seconds = 10))
        assertEquals(600, drawn(display = 120, limit = 60, seconds = 10))
        assertEquals(300, drawn(display = 120, limit = 30, seconds = 10))
        assertEquals(300, drawn(display = 90, limit = 30, seconds = 10))
        assertEquals("every second one", 450, drawn(display = 90, limit = 60, seconds = 10))
        assertEquals("the display is slower already", 600, drawn(display = 60, limit = 60, seconds = 10))
    }
}
