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

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.IOException

/** Switches `AodModule` on and off in Vector. Needs root, and the phone has to restart afterwards. */
object RootAod {
    enum class Result { DONE, NO_ROOT, NO_VECTOR }

    /** As in META-INF/xposed/scope.list. Stands before `init`, which may need it at once. */
    private val SCOPE = listOf("system", "com.android.systemui")

    /**
     * Whether the module is enabled in Vector, by this app or by the user. Vector tells us without root, whenever the
     * user opens this app. The module itself only works after the next restart.
     */
    var isEnabled by mutableStateOf(false)

    init {
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                isEnabled = service.scope.containsAll(SCOPE)
            }

            override fun onServiceDied(service: XposedService) = Unit
        })
    }

    fun switch(on: Boolean, packageName: String): Result {
        val scope = SCOPE.joinToString(" ") { "$it/0" }
        val change = if (on) "enable $packageName && sh \$CLI scope set $packageName $scope" else "disable $packageName"
        return when (runAsRoot("$FIND_VECTOR\nsh \$CLI modules $change || exit $NO_VECTOR")) {
            0 -> Result.DONE.also { isEnabled = on }
            NO_VECTOR -> Result.NO_VECTOR
            else -> Result.NO_ROOT
        }
    }

    /**
     * Phones without a ramdisk, such as the Galaxy S10, have Magisk in their recovery and lose root in a normal start.
     *
     * @return false if the app has no root access and the user has to do it
     */
    fun restart() = runAsRoot("grep -q RECOVERYMODE=true \"\$(magisk --path)/.magisk/config\" 2>/dev/null && reboot recovery || svc power reboot; exit 0") == 0

    private fun runAsRoot(script: String): Int = try {
        val process = ProcessBuilder("su").redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write("[ \$(id -u) = 0 ] || exit $NO_ROOT\n$script\n") }
        Log.i("RootAod", process.inputStream.bufferedReader().use { it.readText() }) // a full pipe would stop it
        process.waitFor()
    } catch (e: IOException) {
        NO_ROOT // no `su` on this phone, or it ended before reading the script
    }

    private const val NO_ROOT = 40
    private const val NO_VECTOR = 41
    private const val FIND_VECTOR =
        "for CLI in /data/adb/modules/zygisk_vector/cli /data/adb/lspd/cli; do [ -f \$CLI ] && break; done; [ -f \$CLI ] || exit $NO_VECTOR"
}
