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

import android.app.UiModeManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.edit

/** What the user chose for the wallpapers. Kept in storage that is readable before the first unlock. */
class WallpaperSettings(context: Context) {
    private val context = context.createDeviceProtectedStorageContext()
    private val preferences = this.context.getSharedPreferences("wallpapers", Context.MODE_PRIVATE)

    /** When the wallpapers show their night look: one of the values below. */
    var night: Int
        get() = preferences.getInt("night", NIGHT_AS_DARK_MODE)
        set(value) {
            preferences.edit { putInt("night", value) }
            context.contentResolver.notifyChange(URI, null) // `NightMode` in the shim listens
        }

    /** When day and night start with [NIGHT_BY_CLOCK], in minutes after midnight. */
    var hours: Hours
        get() = Hours(preferences.getInt("day_start", 7 * 60), preferences.getInt("night_start", 19 * 60))
        set(value) {
            preferences.edit { putInt("day_start", value.day).putInt("night_start", value.night) }
            context.contentResolver.notifyChange(URI, null)
        }

    /** Whether wallpapers move between their scenes: one of the values below. */
    var animations: Int
        get() = preferences.getInt("animations", ANIMATIONS_ON)
        set(value) {
            preferences.edit { putInt("animations", value) }
            context.contentResolver.notifyChange(URI, null) // `Animations` in the shim listens
        }

    /** The most frames per second the wallpapers draw, or 0 for as many as the display shows. */
    var refreshRate: Int
        get() = preferences.getInt("refresh_rate", 0)
        set(value) {
            preferences.edit { putInt("refresh_rate", value) }
            context.contentResolver.notifyChange(URI, null) // `Quality` in the shim listens
        }

    /** The greatest width in pixels the wallpapers are drawn with, or 0 for that of the display. */
    var resolution: Int
        get() = preferences.getInt("resolution", 0)
        set(value) {
            preferences.edit { putInt("resolution", value) }
            context.contentResolver.notifyChange(URI, null)
        }

    /** Whether the app looks for a newer version on every start. */
    var checksUpdates: Boolean
        get() = preferences.getBoolean("checks_updates", true)
        set(value) = preferences.edit { putBoolean("checks_updates", value) }

    /** Where [link] is: as the app knows it, or as the user confirmed it since then. A version that knows another address starts with that. */
    fun address(link: Link): String = preferences.getString("link ${link.address}", null) ?: link.address

    fun setAddress(link: Link, address: String) = preferences.edit { putString("link ${link.address}", address) }

    /** The last new address of [link] that the user did not confirm. */
    fun refusedAddress(link: Link): String? = preferences.getString("refused ${link.address}", null)

    fun refuseAddress(link: Link, address: String) = preferences.edit { putString("refused ${link.address}", address) }

    /** Whether the user does not want to hear about the always-on display with root any more. */
    var hidesRootAod: Boolean
        get() = preferences.getBoolean("hides_root_aod", false)
        set(value) = preferences.edit { putBoolean("hides_root_aod", value) }

    /** During which start of the phone the user was asked to restart it, or -1. */
    var restartAskedAt: Int
        get() = preferences.getInt("restart_asked_at", -1)
        set(value) = preferences.edit { putInt("restart_asked_at", value) }

    /** When the process of a wallpaper last ended itself to start again, see `Restarter` in the shim. */
    var restartedAt: Long
        get() = preferences.getLong("restarted_at", 0)
        set(value) = preferences.edit { putLong("restarted_at", value) }

    /** Where a wallpaper lands on the home screen. */
    fun position(wallpaper: SuperWallpaper) = preferences.getInt(wallpaper.name, 0)

    fun setPosition(wallpaper: SuperWallpaper, position: Int) {
        preferences.edit { putInt(wallpaper.name, position) }
        // A running wallpaper listens for this, as it does on Xiaomi phones.
        context.sendBroadcast(
            Intent("miui.miwallpaper.action.LAND_CHANGE").setPackage(wallpaper.packageName).putExtra("position", position),
        )
    }

    /** How bright a wallpaper is in each scene. Each has its own, because the makers gave them very different light. */
    fun brightness(wallpaper: SuperWallpaper): Brightness {
        fun of(scene: String) = preferences.getInt("brightness_${scene}_${wallpaper.name}", 100)
        return Brightness(of("aod"), of("lock"), of("home"))
    }

    fun setBrightness(wallpaper: SuperWallpaper, value: Brightness) {
        preferences.edit {
            for ((scene, percent) in listOf("aod" to value.aod, "lock" to value.lock, "home" to value.home)) putInt("brightness_${scene}_${wallpaper.name}", percent)
        }
        context.contentResolver.notifyChange(URI, null) // `Brightness` in the shim listens
    }

    companion object {
        const val NIGHT_AS_DARK_MODE = UiModeManager.MODE_NIGHT_AUTO
        const val NIGHT_NEVER = UiModeManager.MODE_NIGHT_NO
        const val NIGHT_ALWAYS = UiModeManager.MODE_NIGHT_YES
        const val NIGHT_BY_CLOCK = UiModeManager.MODE_NIGHT_CUSTOM
        const val ANIMATIONS_ON = 0
        const val ANIMATIONS_OFF = 1
        const val ANIMATIONS_AS_ANDROID = 2
        private val URI: Uri = Uri.parse("content://io.github.huseyinymk.superwallpapers.settings")
    }
}

/** When the [day] and the [night] start, in minutes after midnight. */
data class Hours(val day: Int, val night: Int)

/** In percent of what the makers chose, for the always-on display, the lock screen and the home screen. */
data class Brightness(val aod: Int = 100, val lock: Int = 100, val home: Int = 100)

/** Tells a converted wallpaper the choices that concern it. Called by `Bridge` in the shim. */
class WallpaperSettingsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val wallpaper = SuperWallpaper.of(callingPackage) ?: return null
        val settings = WallpaperSettings(context!!)
        if (method == "restarting") settings.restartedAt = SystemClock.uptimeMillis()
        if (method != "choices") return null
        return Bundle().apply {
            putLong("restarted_at", settings.restartedAt)
            putInt("position", settings.position(wallpaper))
            putInt("night", settings.night)
            putInt("day_start", settings.hours.day)
            putInt("night_start", settings.hours.night)
            putInt("animations", settings.animations)
            putInt("refresh_rate", settings.refreshRate)
            putInt("resolution", settings.resolution)
            val brightness = settings.brightness(wallpaper)
            putInt("brightness_aod", brightness.aod)
            putInt("brightness_lock", brightness.lock)
            putInt("brightness_home", brightness.home)
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
