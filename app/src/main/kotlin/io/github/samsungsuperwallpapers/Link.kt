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

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL

/**
 * A page outside this app. The app knows its [address], but first asks the developer's own server where it is now. So an
 * installed copy still finds it after an account got another name or a project moved, once the user confirmed the new address.
 * The [name] is the server's and must stay the same for ever.
 */
class Link(private val name: String, val address: String) {

    /** The address the server names, or null when it does not answer or names none that is safe to open. */
    fun ask(): String? = try {
        val connection = Updates.connect(URL("https://yamakoglu.com/r/$name"))
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            connection.setRequestProperty("User-Agent", Updates.USER_AGENT)
            if (connection.responseCode in 300..399) connection.getHeaderField("Location")?.let(::checked) else null
        } finally {
            connection.disconnect()
        }
    } catch (e: IOException) {
        null
    }

    companion object {
        /** How many milliseconds the app waits for the server before it uses the address it knows. */
        const val PATIENCE = 3_000

        /** On the developer's own server, so there is nothing to ask. */
        const val WEBSITE = "https://yamakoglu.com/my-projects"

        val DEVELOPER = Link("github", "https://github.com/huseyinymk")
        val SOURCE = Link("swfs-source-code", "${DEVELOPER.address}/super-wallpapers-for-samsung")
        val REPORT = Link("swfs-report", "${SOURCE.address}/issues/new?template=bug_report.yml")
        val UPDATES = Link("swfs-updates", "https://api.github.com/repos/huseyinymk/super-wallpapers-for-samsung/releases?per_page=100")
        val VECTOR = Link("swfs-vector", "https://github.com/JingMatrix/Vector/releases/latest")

        /** Whether two addresses lead to the same page, however they were typed. */
        fun same(one: String, other: String) = one.trimEnd('/').equals(other.trimEnd('/'), ignoreCase = true)

        /** Only encrypted, and without a user name, which can look like the name of another server. */
        private fun checked(address: String): String? = try {
            address.takeIf { URI(it).run { scheme == "https" && host != null && rawUserInfo == null } }
        } catch (e: URISyntaxException) {
            null
        }
    }
}
