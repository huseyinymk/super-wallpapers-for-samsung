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

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** A newer version on GitHub: its number, what changed since the version in use (HTML) and where its APK is. */
data class Release(val version: String, val notes: String, val apk: String)

/** Looks for a newer release on GitHub. */
object Updates {
    const val USER_AGENT = "SuperWallpapersForSamsung"

    /** GitHub's list of releases for programs. Up to 100 of them come at once. */
    private val GITHUB = Regex("https://api\\.github\\.com/repos/([^/]+/[^/]+/releases)(\\?.*)?")

    /** The page with the releases that [address] lists. People can read it. */
    fun pageOf(address: String) = address.replace(GITHUB, "https://github.com/$1")

    /** The newest release at [address] after version [current], or null when there is none. */
    fun after(current: String, address: String): Release? = try {
        // This type brings the release notes as HTML instead of Markdown.
        open(address, "application/vnd.github.html+json") { input -> parse(input.bufferedReader().readText(), current, address) }
    } catch (e: JSONException) {
        throw IOException(e)
    }

    /** Reads GitHub's answer. Who left out versions gets the notes of all of them, the newest first. */
    fun parse(json: String, current: String, address: String): Release? {
        // APKs count only from the same repository, or from the same server when that is not GitHub.
        val home = if (GITHUB.matches(address)) pageOf(address) + "/" else URI(address).resolve("/").toString()
        fun apkOf(release: JSONObject): String? {
            val assets = release.getJSONArray("assets")
            return (0 until assets.length()).map { assets.getJSONObject(it).getString("browser_download_url") }
                .firstOrNull { it.startsWith(home) && it.endsWith(".apk") }
        }
        val releases = JSONArray(json)
        val newer = (0 until releases.length()).map(releases::getJSONObject)
            .filter { !it.getBoolean("prerelease") && isNewer(versionOf(it), current) }
            .sortedWith { a, b -> compare(versionOf(b), versionOf(a)) }
            .dropWhile { apkOf(it) == null } // only a version with an APK can be offered
        val newest = newer.firstOrNull() ?: return null
        val notes = newer.joinToString("") { (if (newer.size > 1) "<h3>${versionOf(it)}</h3>" else "") + notesOf(it) }
        return Release(versionOf(newest), notes, apkOf(newest)!!)
    }

    private fun versionOf(release: JSONObject) = release.getString("tag_name").removePrefix("v")

    private fun notesOf(release: JSONObject) = if (release.isNull("body_html")) "" else release.getString("body_html")

    fun download(release: Release, target: File) = open(release.apk, "*/*") { input ->
        target.outputStream().use(input::copyTo)
        Unit
    }

    /** Tests answer instead of the internet. */
    internal var connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }

    private fun <T> open(url: String, type: String, read: (InputStream) -> T): T {
        val connection = connect(URL(url))
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", type)
            connection.setRequestProperty("User-Agent", USER_AGENT)
            return connection.inputStream.use(read)
        } finally {
            connection.disconnect()
        }
    }

    fun isNewer(latest: String, current: String) = compare(latest, current) > 0

    /** Compares versions such as "v0.10.0" and "0.9.0" number by number. */
    private fun compare(one: String, other: String): Int {
        val (a, b) = listOf(one, other).map { version -> NUMBER.findAll(version).map { it.value.toInt() }.toList() }
        return (0 until maxOf(a.size, b.size)).map { a.getOrElse(it) { 0 }.compareTo(b.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } ?: 0
    }

    private val NUMBER = Regex("\\d{1,9}")
}
