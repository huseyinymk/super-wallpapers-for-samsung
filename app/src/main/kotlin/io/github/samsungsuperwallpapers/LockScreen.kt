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

import android.app.WallpaperManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

object LockScreen {
    /**
     * Gives the lock screen the phone's default wallpaper after the live wallpaper in use was removed.
     *
     * Before Android 14 a live wallpaper covers the home screen and the lock screen, but when it is gone, One UI 4.1 only
     * restores the home screen. The lock screen stayed black on a Galaxy S10, whose default is a set of changing pictures.
     */
    suspend fun restore(manager: WallpaperManager) {
        // With a number the lock screen has a picture of its own, which the live wallpaper did not cover.
        if (Build.VERSION.SDK_INT >= 34 || manager.getWallpaperId(WallpaperManager.FLAG_LOCK) > 0) return
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(5_000) { while (manager.wallpaperInfo != null) delay(100) } // until Android has noticed
            try {
                manager.clear(WallpaperManager.FLAG_LOCK)
            } catch (e: IOException) {
                Log.w("LockScreen", "The lock screen keeps what it has", e)
            }
        }
    }
}
