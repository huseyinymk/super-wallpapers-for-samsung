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

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer

/**
 * Lets the wallpapers draw as many frames and pixels as the display shows, and lets the shim decide about both and
 * about the time of day. Also lets them wake up at once and stop drawing when they should.
 *
 * To save power their makers draw fewer frames towards the end of a movement: 20 to 40 per second in Xiaomi's, at most
 * 55 in Meizu's. When nothing moves they draw nothing at all, and that stays so. They also draw fewer pixels: 75 % of
 * the width and height in Xiaomi's Unity wallpapers, at most 1080 in width in Meizu's. `Quality` in the shim can lower
 * both again if the user wants that.
 *
 * Each change replaces instructions by others of the same length. A version that lacks these places stays as it is.
 */
internal object Limits {
    /** [new] may have an "@" where the number of the method `getInt` belongs, see [ask]. */
    private class Change(val type: String, val method: String, val old: Regex, val new: String)

    /**
     * `Settings.Secure.getInt(null, name, 0)`, which leads to `Bridge` in the shim. The result goes to register
     * [result]. The name is a text the code already had, taken over from the group "name".
     */
    private fun ask(result: Int) = "1200 1a01\${name} 1202 7130@1002 0a0$result"

    private fun String.packed() = replace(" ", "")

    private const val BASE = "Lcom/miui/miwallpaper/basesuperwallpaper/SuperWallpaper"

    /**
     * Earth, Moon and Snow Mountain stop drawing 5 s after they became visible and 2 s after they were hidden, but not
     * before the home screen told them its position. If Android starts them again behind a locked screen, they go on
     * until the user unlocks. These are the three jumps that leave the order out, now they do nothing.
     */
    private fun stopEarly(name: String): List<Change> {
        val type = "Lcom/miui/miwallpaper/${name.lowercase()}/superwallpaper/Base${name}SuperWallpaper"
        return listOf(
            Change("$type;", "filamentPause", Regex("(?<=39000300)280e"), "0000"),
            Change("$type;", "sendInitBlockPause", Regex("38000b00"), "00000000"),
            Change("$type\$SuperWallpaperEngine;", "onVisibilityChanged", Regex("38002100"), "00000000"),
        )
    }

    private val CHANGES = listOf(
        // Every frame these three decide by the refresh rate and the kind of movement whether to skip it. Now the shim
        // decides: 0 leads to the code that draws, anything else to the code that only waits for the next frame.
        Change(
            "Lcom/miui/mrengine/EarthMrePlayer\$FrameCallback;", "doFrame",
            Regex("^5490.{60}(?=.{396}1a07(?<name>.{4}).{1020}549a.{4}7110.{8}0c0a390a0600.{68}5490.{4}7110.{8}0c0039000600)"),
            "${ask(0)} 1a07\${name} 1208 38008201 29006701 0000".packed(),
        ),
        Change(
            "Lcom/miui/mrengine/MoonMrePlayer\$FrameCallback;", "doFrame",
            Regex("^5480.{60}(?=.{24}1a05(?<name>.{4}).{416}5489.{4}7110.{8}0c0939090600.{524}5480.{4}7110.{8}0c0039000600)"),
            "${ask(0)} 1a05\${name} 1206 38000001 29007300 0000".packed(),
        ),
        Change(
            "Ln2/a\$a;", "doFrame", // Snow Mountain
            Regex("^52b0.{40}(?=.{48}1a05(?<name>.{4}).{108}54b0.{4}5402.{4}5400.{4}6e20.{8}283a.{224}120138010300)"),
            "${ask(1)} 39012c00 286c".packed(),
        ),
        // What Xiaomi's code tells Unity as the refresh rate of the display.
        Change(
            "$BASE;", "getRefreshRate",
            Regex("^6e10.{108}1a03(?<name>.{4}).{60}(?=0f00$)"), ask(0).packed() + "0000".repeat(37),
        ),
        // Xiaomi's wake up with a command from Android 14 on (more than 33), before that with a broadcast that arrives 0.3 s
        // later, and then wait for another 0.1 s. But Android sends the command from Android 12 on. `UnlockNotifier` in the
        // shim has to know this number too.
        Change("Lcom/miui/miwallpaper/utils/SystemBuildUtils;", "isAndroidUAtLeast", Regex("13012100(?=3610)"), "13011e00"),
        Change("Ll2/b;", "a", Regex("13012100(?=3610)"), "13011e00"), // Snow Mountain
        // Snow Mountain's part of the changes described at [stopEarly].
        Change("$BASE;", "h", Regex("(?<=39000300)2835"), "0000"),
        Change("$BASE\$SuperWallpaperEngine;", "onVisibilityChanged", Regex("38040a00"), "00000000"),
        Change("$BASE\$SuperWallpaperEngine;", "onVisibilityChanged", Regex("38001b00"), "00000000"),
        // Meizu's limit starts at 60 frames per second, now at 1000, and only the shim changes it any more.
        Change("Lcom/meizu/flyme/sdkstage/wallpaper/i;", "<init>", Regex("13003c00"), "1300e803"),
        Change("Lcom/meizu/flyme/sdkstage/wallpaper/i;", "p", Regex("^5901.{4}"), "00000000"),
        // The scale for phones that are not Xiaomi's is 0.75, now 1.
        Change("Lcom/miui/miwallpaper/basesuperwallpaper/SuperWallpaperHelper;", "getResScale", Regex("15(?<register>0.)403f"), "15\${register}803f"),
    ) + stopEarly("Earth") + stopEarly("Moon") + listOf("Lcom/meizu/flyme/sdkstage/wallpaper/h;", "Lt1/m;", "Lu1/b;", "Le2/b;").map {
        // The greatest width is 1080 pixels or a share of that, now 16384.
        Change(it, "S", Regex("15(?<register>0.)8744"), "15\${register}8046")
    }

    /** Changes [dex] in place and returns in how many places. Its settings calls have to lead to the shim already. */
    fun unlockDex(dex: ByteArray): Int {
        val getInt = DexPatcher.methodNumber(dex, "Landroid/provider/Settings\$Securf;", "getInt", "ILLI")
        return CHANGES.count { ('@' !in it.new || getInt != null) && DexPatcher.replaceCode(dex, it.type, it.method, it.old, it.new.replace("@", getInt.orEmpty())) }
    }

    /** Changes Unity's [engine] in place and returns in how many places. */
    fun unlockUnity(engine: ByteArray): Int {
        val code = ByteBuffer.wrap(engine).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        return listOf(drawEveryFrame(code), allowFewFrames(code), setTime(code), startGeometrySharp(code), limitGeometry(code)).count { it }
    }

    /**
     * The end of `OnDemandRendering.set_renderFrameInterval`, which makes Unity draw only every nth frame: the greater
     * one of 1 and the wish becomes n, now of 1 and 1. All of Xiaomi's own code for that goes through it.
     */
    private fun drawEveryFrame(code: IntBuffer): Boolean {
        val place = code.find(
            "52800020 2a1303e1 aa1f03e2 * f9400288 2a0003f3 b940e109 35000089 " +
                "aa0803e0 * f9400288 f9405d08 b9000113 a9414ff4 a8c257fe d65f03c0",
        ) ?: return false
        code.put(place + 1, 0x52800021) // mov w1, #1
        return true
    }

    /** Mars takes 90 instead of a lower refresh rate than that, now it takes what it is told. */
    private fun allowFewFrames(code: IntBuffer): Boolean {
        val place = code.find("71016a7f 52800b49 1a89c273") ?: return false
        code.put(place + 2, 0xd503201f.toInt()) // nop, where csel chose the 90
        return true
    }

    /**
     * Saturn and Mars look at the clock. Their command "Speed_n", which nobody uses, set the speed of time to n; now it
     * calls `TimeChange`, which sets the time of day, with n / 65536 of a day.
     */
    private fun setTime(code: IntBuffer): Boolean {
        val timeChange = code.find(
            "fc1d0fe8 a90157fe a9024ff4 * * * * 4ea01c08 aa0003f3 370000c8 * * * 52800028 * * * " +
                "f9400280 b940e008 35000048 * 52800020 aa1f03e1 * 52a7f808 * a9424ff4 a94157fe fc4307e8 d65f03c0",
        ) ?: return false
        val speed = code.find("a9424ff4 a94157f6 1e220000 aa1f03e0 f84307fe *") ?: return false
        code.write(
            speed,
            0x1e02c000, // scvtf s0, w0, #16
            0xaa1303e0, // mov x0, x19
            0xa9424ff4, 0xa94157f6, 0xf84307fe, // restores the registers, as before
            0x14000000L or distance(speed + 5, timeChange), // b TimeChange
        )
        return true
    }

    /** At its start Geometry takes the scale 0.75 from a field and calls `SetResolution`; now it takes 1. */
    private fun startGeometrySharp(code: IntBuffer): Boolean {
        val start = code.find(GEOMETRY_START) ?: return false
        code.put(start + 3, 0x1e2e1000) // fmov s0, #1.0
        return true
    }

    /**
     * Geometry listens neither to the scale nor to the refresh rate it is told. Its command "Speed_n" now calls
     * `SetRefresh` with n if that is less than 256, otherwise `SetResolution` with n / 1024. There is room for that in
     * `SetRefresh`, where a part only served to draw fewer frames.
     */
    private fun limitGeometry(code: IntBuffer): Boolean {
        val start = code.find(GEOMETRY_START.replace("bd405260", "1e2e1000")) ?: return false
        val speed = code.find("a9424ff4 a94157f6 f94007fe 1e220000 aa1f03e0 fc4307e8 *") ?: return false
        val setRefresh = code.find("a9be57fe a9014ff4 * * 2a0103f3 aa0003f4 37000128 * * * * * * 52800028 * 7100f67f b9006693 540001eb f9401288") ?: return false
        val setResolution = start + 9 + (code[start + 9] shl 6 shr 6) // the target of the last instruction
        val room = setRefresh + 18
        code.write(
            speed,
            0x2a0003e1, // mov w1, w0
            0xaa1303e0, // mov x0, x19
            0xa9424ff4, 0xa94157f6, 0xf94007fe, 0xfc4307e8,
            0x14000000L or distance(speed + 6, room), // b room
        )
        code.write(
            room - 1,
            0x1400000f, // b, where b.lt was: always past the room
            0x7104003f, // cmp w1, #256
            0x5400000bL or (distance(room + 1, setRefresh) and 0x7ffff shl 5), // b.lt SetRefresh
            0x1e02d820, // scvtf s0, w1, #10
            0x14000000L or distance(room + 3, setResolution), // b SetResolution
        )
        return true
    }

    private const val GEOMETRY_START = "bd005660 bd005e60 * bd405260 1e220001 bd005a61 bd006261 aa1303e0 a8c14ffe *"

    private fun IntBuffer.write(place: Int, vararg instructions: Long) =
        instructions.forEachIndexed { index, instruction -> put(place + index, instruction.toInt()) }

    /** As the instruction `b` wants it. */
    private fun distance(from: Int, to: Int) = (to - from).toLong() and 0x3ffffff

    /** Where these instructions are, if that is exactly one place. A "*" is an address, which differs in every file. */
    private fun IntBuffer.find(instructions: String): Int? {
        val wanted = instructions.split(' ').map { if (it == "*") null else it.toLong(16).toInt() }
        val first: Int = wanted[0]!! // looked at alone, because an engine has millions of instructions
        var found: Int? = null
        for (at in 0..limit() - wanted.size) {
            if (this[at] != first || !wanted.indices.all { wanted[it] == null || wanted[it] == this[at + it] }) continue
            if (found != null) return null
            found = at
        }
        return found
    }
}
