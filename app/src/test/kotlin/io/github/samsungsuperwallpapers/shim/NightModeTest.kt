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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NightModeTest {
    private fun at(hour: Int, minute: Int = 0) = hour * 60 + minute

    @Test fun `day and night change at the hours the user set`() {
        assertFalse(NightMode.isDay(at(6, 59), at(7), at(19)))
        assertTrue(NightMode.isDay(at(7), at(7), at(19)))
        assertTrue(NightMode.isDay(at(18, 59), at(7), at(19)))
        assertFalse(NightMode.isDay(at(19), at(7), at(19)))
        assertFalse(NightMode.isDay(at(0), at(7), at(19)))
    }

    @Test fun `a day may go on after midnight`() {
        assertTrue(NightMode.isDay(at(1), at(10), at(2)))
        assertFalse(NightMode.isDay(at(2), at(10), at(2)))
        assertTrue(NightMode.isDay(at(23), at(10), at(2)))
    }

    @Test fun `there is only night when the day ends as it starts`() {
        for (time in 0 until at(24)) {
            assertFalse(NightMode.isDay(time, at(7), at(7)))
            assertFalse(NightMode.stretch(time, at(7), at(7), at(21), at(5)) in at(5)..at(21))
        }
    }

    /** Earth's day is from 5 to 21 o'clock. */
    @Test fun `the engine sees its own day and night during the user's`() {
        for ((day, night) in listOf(at(7) to at(19), at(10) to at(2), at(0, 30) to at(23, 45), at(5) to at(21), at(12) to at(12, 5))) {
            for (time in 0 until at(24)) {
                val isDay = NightMode.isDay(time, day, night)
                val shown = if (isDay) NightMode.stretch(time, day, night, at(5), at(21)) else NightMode.stretch(time, night, day, at(21), at(5))
                assertEquals("$time in $day..$night", isDay, shown in at(5, 1)..at(20, 59))
            }
        }
    }

    @Test fun `noon is noon and the evening is the evening`() {
        assertEquals(at(13), NightMode.stretch(at(13), at(7), at(19), at(5), at(21)))
        assertEquals("to a minute", at(17) - 1, NightMode.stretch(at(16), at(7), at(19), at(5), at(21)))
        assertEquals(at(1), NightMode.stretch(at(1), at(19), at(7), at(21), at(5)))
    }

    @Test fun `always day and always night are far from dawn and dusk`() {
        assertEquals(at(12, 12), NightMode.middle(at(5), at(21)))
        assertEquals(at(0, 36), NightMode.middle(at(21), at(5)))
        assertEquals("Snow Mountain's late morning", at(11, 51), NightMode.middle(at(6), at(19)))
    }
}
