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

import android.content.ComponentName
import androidx.annotation.DrawableRes
import io.github.samsungsuperwallpapers.converter.WallpaperConverter

/** One wallpaper inside a package: its name and its class. */
class Style(val title: String, val className: String)

/**
 * The supported wallpaper packages. Their names are the same in every language, as in Android's own screens.
 * [picture] is our own drawing for a wallpaper that is not installed yet. The makers' pictures are only in their apps.
 */
enum class SuperWallpaper(
    val title: String,
    page: String,
    @param:DrawableRes val picture: Int,
    original: String? = null,
    styles: List<Style>? = null,
) {
    EARTH("Earth", "xiaomi-inc/superwallpaperearth", R.drawable.picture_earth),
    MOON("Moon", "xiaomi-inc/the-moon-super-wallpapers", R.drawable.picture_moon),
    MARS("Mars", "xiaomi-inc/superwallpapermars", R.drawable.picture_mars),
    SATURN("Saturn", "xiaomi-inc/superwallpapersaturn", R.drawable.picture_saturn),
    GEOMETRY("Geometry", "xiaomi-inc/superwallpapergeometry", R.drawable.picture_geometry),
    SNOWMOUNTAIN("Snow Mountain", "xiaomi-inc/superwallpapersnowmountain", R.drawable.picture_snowmountain),
    FLYME(
        "Flyme", "ouxyl/flyme-alive-wallpapers-ouxyls-port", R.drawable.picture_flyme,
        "com.flyme.alivewallpaper", FLYME_STYLES,
    );

    private val id = name.lowercase()

    /** The converted wallpaper. It can be installed next to [originalPackage]. */
    val packageName = "io.github.huseyinymk.superwallpapers.$id"

    /** The maker's app. */
    val originalPackage = original ?: "com.miui.miwallpaper.$id"

    /** The maker's class of a package with one wallpaper, as Xiaomi's are. Only one class per package can get Samsung's name. */
    val singleService = if (styles == null) "$originalPackage.superwallpaper.${id.replaceFirstChar(Char::uppercase)}SuperWallpaper" else null

    /** Meizu's package has several wallpapers. */
    val styles = styles ?: listOf(Style(title, WallpaperConverter.AOD_SERVICE))

    /** The name Android shows. Its important part comes first, because long names are cut at the end. */
    val label = label(title)

    /** For a package with several wallpapers: the names Android shows, by their class. */
    val serviceLabels = styles.orEmpty().associate { it.className to label(it.title) }

    /** The makers' own uploads, and the one known port. A search would list others first, and those cannot be converted. */
    val downloadPage = Link("swfs-apk-$id", "https://www.apkmirror.com/apk/$page/")

    /** @param position which of the [styles], for a package with several */
    fun service(position: Int) = ComponentName(packageName, (styles.getOrNull(position) ?: styles[0]).className)

    private fun label(title: String) = "$title - Super Wallpaper"

    companion object {
        fun of(packageName: String?) = entries.find { it.packageName == packageName || it.originalPackage == packageName }
    }
}

/**
 * Meizu's names, in Meizu's order. The other nine in its package, videos and bubbles, have no scene for the Always On
 * Display. Two are called "Space" there; their Chinese names are "Space Silver" and "Interstellar".
 */
private val FLYME_STYLES = listOf(
    Style("Passion", "com.flyme.alive.mixer.CosmicPhoenixWallpaperV1"),
    Style("Infinite", "com.flyme.alive.mixer.CosmicPhoenixWallpaperV2"),
    Style("Future", "com.flyme.alive.mixer.CosmicPhoenixWallpaperV3"),
    Style("Interstellar", "com.flyme.alive.mixer.CosmicPhoenixWallpaperV4"),
    Style("Star", "com.flyme.alive.mixer.CosmicPhoenixWallpaperV5"),
    Style("Beyond", "com.meizu.flyme.sdkstage.wallpaper.cosmic.CosmicWallpaperV4"),
    Style("Rush", "com.flyme.alive.CosmicWallpaperV6"),
    Style("Crush", "com.flyme.alive.CosmicWallpaperV7"),
    Style("Dawn", "com.flyme.alive.CosmicWallpaperV8"),
    Style("Space Silver", "com.flyme.alive.CosmicWallpaperV9"),
    Style("Vanguard", "com.flyme.alive.CosmicWallpaperV10"),
    Style("Nebula", "com.meizu.flyme.sdkstage.wallpaper.cosmic.CosmicWallpaper"),
    Style("Stardust", "com.flyme.alive.CosmicWallpaperV11"),
    Style("Midnight", "com.flyme.alive.CosmicWallpaperV12"),
    Style("Sunrise", "com.meizu.flyme.sdkstage.wallpaper.cosmic.CosmicWallpaperV3"),
    Style("Daybreak", "com.flyme.alive.CosmicWallpaperV13"),
    Style("Purple Twilight", "com.flyme.alive.CosmicWallpaperV14"),
    Style("White", "com.flyme.alive.CosmicWallpaperV15"),
)
