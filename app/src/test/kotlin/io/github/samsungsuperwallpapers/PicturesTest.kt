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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.math.abs

/** Our own drawings from `tools/draw_pictures.py`, and the small copies of the makers' pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    private val resources = getApplicationContext<Application>().resources

    @Test fun `all pictures have the size of the card`() {
        for (wallpaper in SuperWallpaper.entries) {
            val picture = BitmapFactory.decodeResource(resources, wallpaper.picture)
            assertEquals(wallpaper.name, 368 to 704, picture.width to picture.height)
        }
    }

    /**
     * The mountain once was drawn twice as high as wide. Its rocks became upright stripes, so the light changed 2.3 times
     * as much from left to right as from top to bottom.
     */
    @Test fun `the mountain is not squeezed`() {
        val picture = BitmapFactory.decodeResource(resources, SuperWallpaper.SNOWMOUNTAIN.picture)
        val across = change(picture, 1, 0)
        val down = change(picture, 0, 1)
        assertTrue("${across / down}", across / down < 1.8)
    }

    /** The app loads the pictures again whenever it is opened, also while an earlier try is still writing them. */
    @Test fun `a small copy is only there when it is complete`() {
        val file = File(getApplicationContext<Application>().cacheDir, "thumbnails/test-660.webp")
        val sizes = mutableSetOf<Long>()
        val isWatching = CountDownLatch(1)
        val watcher = thread {
            isWatching.countDown()
            while (!Thread.interrupted()) if (file.exists()) sizes += file.length()
        }
        isWatching.await()
        assertNotNull(Thumbnails(getApplicationContext()).load(resources, SuperWallpaper.MARS.picture, "test", 660))
        watcher.interrupt()
        watcher.join()
        assertEquals(setOf(file.length()), sizes + file.length())
    }

    /** How much the light changes on average from one pixel to the next one in this direction, on the mountain's slope. */
    private fun change(picture: Bitmap, dx: Int, dy: Int): Double {
        fun light(x: Int, y: Int) = Color.luminance(picture.getPixel(x, y))
        return (picture.height * 55 / 100 until picture.height * 85 / 100).flatMap { y ->
            (0 until picture.width - 1).map { x -> abs(light(x + dx, y + dy) - light(x, y)).toDouble() }
        }.average()
    }
}
