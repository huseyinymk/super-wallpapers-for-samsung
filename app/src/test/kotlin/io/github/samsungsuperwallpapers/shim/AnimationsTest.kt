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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AnimationsTest {
    /**
     * Both animate with Android's animators and count on the normal speed. They set it themselves before every scene, but
     * Android refuses that to an app made for Android 10 or newer.
     */
    @Test fun `Earth and Moon always get the normal speed`() {
        for (id in listOf("earth", "moon")) for (chosen in listOf(0f, 0.5f, 1f)) assertEquals(id, 1f, Animations.speed("x.$id", chosen), 0f)
    }

    @Test fun `the others move at the chosen speed`() {
        for (id in listOf("flyme", "snowmountain", "saturn")) for (chosen in listOf(0f, 0.5f, 1f)) assertEquals(id, chosen, Animations.speed("x.$id", chosen), 0f)
    }
}
