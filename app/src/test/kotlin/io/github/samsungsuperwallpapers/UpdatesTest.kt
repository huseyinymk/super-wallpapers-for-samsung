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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // for Android's JSON classes
class UpdatesTest {
    private fun apk(version: String) = "${Link.SOURCE.address}/releases/download/v$version/app.apk"

    private fun release(version: String, notes: String? = "<p>New in $version</p>", apk: String = apk(version), isTest: Boolean = false) =
        """{"tag_name": "v$version", "prerelease": $isTest, "body_html": ${notes?.let { "\"$it\"" }}, "assets": [
            {"browser_download_url": "${apk(version).replace("app.apk", "mapping.txt")}"}, {"browser_download_url": "$apk"}]}"""

    private fun parse(vararg releases: String, current: String = "1.0.0", address: String = Link.UPDATES.address) =
        Updates.parse(releases.joinToString(",", "[", "]"), current, address)

    @Test fun `a release is read`() = assertEquals(Release("1.0.1", "<p>New in 1.0.1</p>", apk("1.0.1")), parse(release("1.0.1"), release("1.0.0")))

    @Test fun `a release without notes has empty ones`() = assertEquals("", parse(release("1.0.1", notes = null))!!.notes)

    /** Only the notes of the newest version were shown, and nobody heard of the changes in between. */
    @Test fun `who left out versions reads the changes of all of them, the newest first`() {
        val notes = listOf("1.0.10", "1.0.9", "1.0.2").joinToString("") { "<h3>$it</h3><p>New in $it</p>" }
        // GitHub sorts by date, and an old version can get a late correction.
        val found = parse(release("1.0.2"), release("1.0.10"), release("1.0.9"), release("1.0.1"), release("1.0.0"), current = "1.0.1")
        assertEquals(Release("1.0.10", notes, apk("1.0.10")), found)
    }

    @Test fun `a version without an APK is not offered, but its changes are in the next one`() {
        val empty = "${Link.SOURCE.address}/app.zip"
        assertEquals("1.0.2", parse(release("1.0.3", apk = empty), release("1.0.2"))!!.version)
        assertEquals("<h3>1.0.3</h3><p>New in 1.0.3</p><h3>1.0.2</h3><p>New in 1.0.2</p>", parse(release("1.0.3"), release("1.0.2", apk = empty))!!.notes)
    }

    @Test fun `only an APK of this project counts`() =
        assertNull(parse(release("1.0.1", apk = "https://github.com/somebody/else/releases/download/v1.0.1/app.apk")))

    /** The user confirmed the new address, so its APKs count, but only those. */
    @Test fun `after a move only an APK from the new place counts`() {
        fun find(address: String, apk: String) = parse(release("1.0.1", apk = apk), address = address)?.apk
        val moved = "https://api.github.com/repos/somebody/new-place/releases?per_page=100"
        val apk = "https://github.com/somebody/new-place/releases/download/v1.0.1/app.apk"
        assertEquals(apk, find(moved, apk))
        assertNull(find(moved, apk("1.0.1")))
        assertNull(find(moved, "https://github.com/somebody/new-place-2/releases/download/v1.0.1/app.apk"))
        val elsewhere = "https://codeberg.org/api/v1/repos/somebody/new-place/releases"
        assertEquals("https://codeberg.org/a/app.apk", find(elsewhere, "https://codeberg.org/a/app.apk"))
        assertNull(find(elsewhere, "https://codeberg.org.example.org/a/app.apk"))
        assertNull(find(elsewhere, "http://codeberg.org/a/app.apk"))
    }

    @Test fun `nothing is offered without a newer version`() {
        assertNull(parse())
        assertNull(parse(release("1.0.0"), release("0.9.0")))
        assertNull(parse(release("1.0.1", isTest = true)))
    }

    @Test fun `a higher version is newer`() {
        assertTrue(Updates.isNewer("v0.3.0", "0.2.0"))
        assertTrue(Updates.isNewer("0.2.1", "0.2.0"))
        assertTrue(Updates.isNewer("v1.0", "0.9.9"))
        assertTrue(Updates.isNewer("v0.10.0", "0.9.0"))
        assertTrue(Updates.isNewer("v0.2.0.1", "0.2.0"))
    }

    @Test fun `the same or a lower version is not newer`() {
        assertFalse(Updates.isNewer("v0.2.0", "0.2.0"))
        assertFalse(Updates.isNewer("v0.2", "0.2.0"))
        assertFalse(Updates.isNewer("v0.1.9", "0.2.0"))
    }

    @Test fun `a tag without a number is not newer`() = assertFalse(Updates.isNewer("nightly", "0.2.0"))
}
