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

import android.os.Bundle
import android.service.wallpaper.WallpaperService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UnlockNotifierTest {
    private val commands = mutableListOf<String>()

    /** Shaped like Xiaomi's classes: the base class keeps the running wallpaper and its engine in fields. */
    abstract class BaseWallpaper : WallpaperService() {
        @Suppress("unused") private var other: String? = "not an engine"
        private var engine: CommandEngine? = null
        lateinit var commands: MutableList<String>

        override fun onCreateEngine(): Engine = CommandEngine().also { engine = it }

        inner class CommandEngine : Engine() {
            override fun onCommand(action: String, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
                commands += action
                return null
            }
        }

        companion object {
            @JvmField var current: BaseWallpaper? = null
        }
    }

    class Wallpaper : BaseWallpaper()

    @Test fun `an unlock reaches the engine of the running wallpaper`() {
        val wallpaper = Robolectric.buildService(Wallpaper::class.java).get()
        wallpaper.commands = commands
        BaseWallpaper.current = wallpaper
        wallpaper.onCreateEngine()

        UnlockNotifier.notifyEngine(Wallpaper::class.java)

        assertEquals(listOf("android.wallpaper.keyguardgoingaway"), commands)
    }

    /** The converter makes the wallpapers wait for commands from Android 12 on. Only Android 14 and 15 send the one for unlocking to every app. */
    @Test fun `the shim tells of unlocking where Android does not`() =
        assertEquals(listOf(31, 32, 33, 36, 37), (30..37).filter(UnlockNotifier::isNeeded))

    @Test fun `an unlock before the wallpaper runs is ignored`() {
        BaseWallpaper.current = null
        UnlockNotifier.notifyEngine(Wallpaper::class.java)

        BaseWallpaper.current = Robolectric.buildService(Wallpaper::class.java).get() // has no engine yet
        UnlockNotifier.notifyEngine(Wallpaper::class.java)
    }
}
