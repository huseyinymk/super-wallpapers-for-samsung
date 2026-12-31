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

package io.github.samsungsuperwallpapers.converter

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class LimitsTest {
    /** The end of Unity's `OnDemandRendering.set_renderFrameInterval`, with two calls to unknown places. */
    private val function = words(
        "52800020 2a1303e1 aa1f03e2 97fbaf87 f9400288 2a0003f3 b940e109 35000089 " +
            "aa0803e0 97ddefe6 f9400288 f9405d08 b9000113 a9414ff4 a8c257fe d65f03c0",
    )

    private fun words(hex: String) = hex.split(' ').flatMap { it.chunked(2).reversed() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test fun `Unity skips no frames any more`() {
        val engine = ByteArray(64) + function + ByteArray(64)
        val expected = engine.clone().also { words("52800021").copyInto(it, 64 + 4) } // mov w1, #1
        assertEquals(1, Limits.unlockUnity(engine))
        assertArrayEquals(expected, engine)
        assertEquals("already done", 0, Limits.unlockUnity(engine))
    }

    @Test fun `Mars takes the refresh rate it is told`() {
        val engine = words("71016a7f 52800b49 1a89c273 f9400100")
        assertEquals(1, Limits.unlockUnity(engine))
        assertArrayEquals("no choice between the rate and 90", words("71016a7f 52800b49 d503201f f9400100"), engine)
    }

    @Test fun `an unknown engine stays as it is`() {
        for (engine in listOf(ByteArray(0), ByteArray(4096), function + function, ByteArray(2) + function, function.copyOf(60))) {
            val before = engine.clone()
            assertEquals(0, Limits.unlockUnity(engine))
            assertArrayEquals(before, engine)
        }
    }

    @Test fun `the limits of all real wallpapers are found once`() {
        val apks = File(System.getProperty("realApks")).listFiles { f -> f.extension == "apk" }.orEmpty()
        assumeTrue("no original APKs on this machine", apks.isNotEmpty())
        for (apk in apks) ZipFile(apk).use { zip ->
            val name = apk.name.removeSuffix(".apk").substringAfterLast('.')
            var engines = 0
            var places = 0
            for (entry in zip.entries()) {
                fun read() = zip.getInputStream(entry).use { it.readBytes() }
                if (entry.name == "lib/arm64-v8a/libil2cpp.so") engines = Limits.unlockUnity(read())
                if (entry.name.matches(Regex("classes\\d*\\.dex"))) {
                    val dex = read().also(DexPatcher::redirectSettings)
                    places += Limits.unlockDex(dex)
                    assertEquals("$name, already done", 0, Limits.unlockDex(dex))
                }
            }
            assertEquals(name, mapOf("saturn" to 2, "mars" to 3, "geometry" to 3)[name] ?: 0, engines)
            assertEquals(name, mapOf("earth" to 7, "moon" to 7, "snowmountain" to 5, "alivewallpaper" to 6)[name] ?: 3, places)
        }
    }

    /**
     * A wallpaper that started again behind a locked screen went on drawing until the home screen was seen: in three
     * places it left out the order to stop as long as it did not have the position of the home screen.
     */
    @Test fun `Earth, Moon and Snow Mountain stop drawing before they have seen the home screen`() {
        val xiaomi = "Lcom/miui/miwallpaper"
        val conditions = mapOf(
            "snowmountain" to "$xiaomi/basesuperwallpaper/SuperWallpaper".let {
                listOf(
                    Triple("$it;", "h", "390003002835"), // the order itself
                    Triple("$it\$SuperWallpaperEngine;", "onVisibilityChanged", "38040a00"), // 5 s after it became visible
                    Triple("$it\$SuperWallpaperEngine;", "onVisibilityChanged", "38001b00"), // 2 s after it was hidden
                )
            },
        ) + listOf("Earth", "Moon").associate { name ->
            val type = "$xiaomi/${name.lowercase()}/superwallpaper/Base${name}SuperWallpaper"
            name.lowercase() to listOf(
                Triple("$type;", "filamentPause", "39000300280e"),
                Triple("$type;", "sendInitBlockPause", "38000b00"),
                Triple("$type\$SuperWallpaperEngine;", "onVisibilityChanged", "38002100"),
            )
        }
        for ((name, places) in conditions) {
            val apk = File(System.getProperty("realApks"), "com.miui.miwallpaper.$name.apk")
            assumeTrue("no original APKs on this machine", apk.exists())
            val dexes = ZipFile(apk).use { zip ->
                zip.entries().toList().filter { it.name.matches(Regex("classes\\d*\\.dex")) }.map { entry -> zip.getInputStream(entry).use { it.readBytes() } }
            }
            fun left() = places.filter { (type, method, code) -> dexes.any { DexPatcher.replaceCode(it, type, method, Regex(code), code) } }
            assertEquals("$name, the maker's code", places, left())
            dexes.forEach { DexPatcher.redirectSettings(it); Limits.unlockDex(it) }
            assertEquals(name, emptyList<Any>(), left())
        }
    }
}
