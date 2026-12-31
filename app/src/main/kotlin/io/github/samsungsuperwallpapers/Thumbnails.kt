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

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * Small copies of the pictures inside the wallpaper packages.
 *
 * The originals are up to 2160 x 4680 pixels. Opening them takes seconds in total and 40 MB each, so that is
 * done once, and the small copy is kept in the cache folder.
 */
class Thumbnails(context: Context) {
    private val folder = File(context.cacheDir, "thumbnails")

    /** @param key changes whenever the picture may have changed */
    fun load(resources: Resources, id: Int, key: String, height: Int): ImageBitmap? {
        val file = File(folder, "$key-$height.webp")
        BitmapFactory.decodeFile(file.path)?.let { return it.asImageBitmap() }
        return try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resources, id)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                if (info.size.height > height) decoder.setTargetSize(info.size.width * height / info.size.height, height)
            }
            save(bitmap, file)
            bitmap.asImageBitmap()
        } catch (e: IOException) {
            null
        } catch (e: Resources.NotFoundException) {
            null
        }
    }

    companion object {
        private const val PASSION = "res/drawable-nodpi/mz_wallpaper_cosmic_phoenix_v1.png"
        private const val ICON_SIZE = 432
        private const val BALL_SIZE = 300

        /** An icon for Meizu's wallpapers, which have none: the ball of "Passion" on black, like the planets on Xiaomi's icons. */
        fun flymeIcon(apk: File): ByteArray? = ZipFile(apk).use { zip ->
            val picture = zip.getInputStream(zip.getEntry(PASSION) ?: return null).use(BitmapFactory::decodeStream) ?: return null
            // The picture is 896 x 1992 and shows half of the ball. This part is inside it and has all of its colours.
            val ball = Bitmap.createBitmap(picture, 176, 700, 720, 720).scale(BALL_SIZE, BALL_SIZE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(ball, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            val icon = createBitmap(ICON_SIZE, ICON_SIZE)
            Canvas(icon).run {
                drawColor(Color.BLACK)
                translate((ICON_SIZE - BALL_SIZE) / 2f, (ICON_SIZE - BALL_SIZE) / 2f)
                drawCircle(BALL_SIZE / 2f, BALL_SIZE / 2f, BALL_SIZE / 2f, paint)
            }
            ByteArrayOutputStream().also { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
    }

    private fun save(bitmap: Bitmap, file: File) {
        // Gets its name when it is complete, because the same picture can be loaded twice at once.
        val part = File(folder, "${file.name}.${System.nanoTime()}")
        try {
            folder.mkdirs()
            val isComplete = part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }
            if (isComplete) part.renameTo(file) else part.delete()
        } catch (e: IOException) {
            part.delete() // No space: the picture is opened from the package again next time.
        }
    }
}
