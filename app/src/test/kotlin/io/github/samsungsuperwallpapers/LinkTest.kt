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

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.cert.Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** The app asks the developer's server where its pages are, and the user when the answer is a new one. */
@RunWith(RobolectricTestRunner::class)
class LinkTest {
    private val app = getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private val offline: () -> String? = { throw IOException("offline") }

    /** What the server answers: an address, or null for "404 Not Found". */
    private var server = offline
    private var gitHub: (String) -> InputStream = { throw IOException("offline") }
    private val connect = Updates.connect

    @Before fun setUp() {
        WallpaperSettings(app).checksUpdates = false
        Updates.connect = { url ->
            asked += url.toString()
            if (url.host == "yamakoglu.com") Redirect(url, server) else Connection(url) { gitHub(url.toString()) }
        }
    }

    @After fun tearDown() {
        Updates.connect = connect
    }

    private fun waitUntil(isDone: () -> Boolean) {
        repeat(100) {
            ShadowLooper.idleMainLooper()
            if (isDone()) return
            Thread.sleep(20)
        }
        throw AssertionError("Still waiting")
    }

    private fun MainViewModel.isWaiting() = move == null && confirmation == null

    /** Taps on [link], and returns the page that opens at once, or null when the app asks first. */
    private fun MainViewModel.tap(link: Link): String? {
        open(link)
        waitUntil { !isWaiting() }
        return opened()
    }

    private fun MainViewModel.opened(): String? {
        val page = confirmation
        confirmation = null
        if (page != null) assertEquals(Intent.ACTION_VIEW, page.action)
        return page?.dataString
    }

    private fun MainViewModel.answer(isConfirmed: Boolean): String? {
        move!!.answer(isConfirmed)
        waitUntil { move == null }
        ShadowLooper.idleMainLooper()
        return opened()
    }

    /** Installed copies ask for these names for ever, and the owner entered these addresses on the server. */
    @Test fun `the names and addresses are those on the server`() {
        val gitHub = "https://github.com/huseyinymk"
        val apkMirror = "https://www.apkmirror.com/apk/xiaomi-inc"
        val expected = mapOf(
            "github" to gitHub,
            "swfs-source-code" to "$gitHub/super-wallpapers-for-samsung",
            "swfs-report" to "$gitHub/super-wallpapers-for-samsung/issues/new?template=bug_report.yml",
            "swfs-updates" to "https://api.github.com/repos/huseyinymk/super-wallpapers-for-samsung/releases?per_page=100",
            "swfs-vector" to "https://github.com/JingMatrix/Vector/releases/latest",
            "swfs-apk-earth" to "$apkMirror/superwallpaperearth/",
            "swfs-apk-moon" to "$apkMirror/the-moon-super-wallpapers/",
            "swfs-apk-mars" to "$apkMirror/superwallpapermars/",
            "swfs-apk-saturn" to "$apkMirror/superwallpapersaturn/",
            "swfs-apk-geometry" to "$apkMirror/superwallpapergeometry/",
            "swfs-apk-snowmountain" to "$apkMirror/superwallpapersnowmountain/",
            "swfs-apk-flyme" to "https://www.apkmirror.com/apk/ouxyl/flyme-alive-wallpapers-ouxyls-port/",
        )
        val links = listOf(Link.DEVELOPER, Link.SOURCE, Link.REPORT, Link.UPDATES, Link.VECTOR) + SuperWallpaper.entries.map { it.downloadPage }
        for (link in links) link.ask()
        assertEquals(expected.keys.map { "https://yamakoglu.com/r/$it" }, asked)
        assertEquals(expected.values.toList(), links.map { it.address })
    }

    @Test fun `the owner's projects open at once, without asking the server`() {
        Robolectric.buildActivity(MainActivity::class.java).create().use { activity ->
            activity.get().openWebsite()
            assertEquals("https://yamakoglu.com/my-projects", shadowOf(activity.get()).nextStartedActivity.dataString)
        }
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `only a redirect to a safe address counts as an answer`() {
        for (address in listOf("https://example.org/a?b=c", "https://codeberg.org/huseyinymk/")) {
            server = { address }
            assertEquals(address, Link.SOURCE.ask())
        }
        val useless = listOf(
            null, "", "/login", "http://example.org/", "javascript:alert(1)", "intent://example.org/#Intent;end", "https:///a", "not an address",
            "https://github.com@example.org/", // leads to example.org
            "https://g\u0456thub.com/", // with a Cyrillic letter
        )
        for (address in useless) {
            server = { address }
            assertNull("$address", Link.SOURCE.ask())
        }
        server = offline
        assertNull(Link.SOURCE.ask())
    }

    @Test fun `the address the app knows opens without a question`() {
        val known = Link.SOURCE.address
        for (answer in listOf(known, "$known/", known.uppercase().replace("HTTPS", "https"), null)) {
            server = { answer }
            assertEquals(known, MainViewModel(app).tap(Link.SOURCE))
        }
        server = offline
        assertEquals(known, MainViewModel(app).tap(Link.SOURCE))
    }

    @Test fun `a server that does not answer within three seconds is not waited for`() {
        server = {
            Thread.sleep(1_500) // the clock of the test runs faster
            "https://example.org/late"
        }
        val model = MainViewModel(app)
        model.open(Link.SOURCE)
        model.open(Link.DEVELOPER) // a second tap opens nothing more
        ShadowLooper.idleMainLooper(2_900, TimeUnit.MILLISECONDS)
        assertNull(model.confirmation)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        assertEquals(Link.SOURCE.address, model.opened())
        Thread.sleep(1_700)
        ShadowLooper.idleMainLooper()
        assertNull(model.move) // the late answer changes nothing
        assertNull(model.confirmation)
        assertEquals(listOf("https://yamakoglu.com/r/swfs-source-code"), asked)
        server = { Link.SOURCE.address }
        assertEquals(Link.SOURCE.address, model.tap(Link.SOURCE)) // and the next tap works
    }

    @Test fun `a new address opens only after the user confirmed it, and is remembered`() {
        val first = "https://github.com/somebody/new-place"
        server = { first }
        val model = MainViewModel(app)
        assertNull(model.tap(Link.SOURCE))
        assertEquals(Link.SOURCE.address to first, model.move!!.run { expected to address })
        assertEquals(first, model.answer(true))

        assertEquals(first, MainViewModel(app).tap(Link.SOURCE))
        server = offline
        assertEquals(first, MainViewModel(app).tap(Link.SOURCE))
        assertEquals(Link.DEVELOPER.address, MainViewModel(app).tap(Link.DEVELOPER)) // each link by itself

        val second = "https://codeberg.org/somebody/new-place"
        server = { second }
        assertNull(model.tap(Link.SOURCE))
        assertEquals(first to second, model.move!!.run { expected to address })
        assertEquals(second, model.answer(true))
    }

    @Test fun `without the consent nothing opens, and the next tap asks again`() {
        server = { "https://example.org/" }
        val model = MainViewModel(app)
        repeat(2) {
            assertNull(model.tap(Link.SOURCE))
            assertNull(model.answer(false))
        }
        server = offline
        assertEquals(Link.SOURCE.address, model.tap(Link.SOURCE))
    }

    @Test fun `back at the first address nothing is asked, and the other one is forgotten`() {
        server = { "https://example.org/" }
        val model = MainViewModel(app)
        model.tap(Link.SOURCE)
        model.answer(true)
        server = { Link.SOURCE.address }
        assertEquals(Link.SOURCE.address, model.tap(Link.SOURCE))
        server = offline
        assertEquals(Link.SOURCE.address, model.tap(Link.SOURCE))
    }

    /** It is newer than what the user once confirmed. */
    @Test fun `a version of the app that knows another address starts with that one`() {
        server = { "https://example.org/second" }
        val model = MainViewModel(app)
        model.tap(Link("page", "https://example.org/first"))
        model.answer(true)
        server = offline
        assertEquals("https://example.org/second", model.tap(Link("page", "https://example.org/first")))
        assertEquals("https://example.org/third", model.tap(Link("page", "https://example.org/third")))
    }

    @Test fun `the form gets what is known about the phone, the server does not`() {
        server = { Link.REPORT.address }
        val model = MainViewModel(app)
        model.open(Link.REPORT, mapOf("device" to "SM-S948B, Android 16", "app_version" to "1.0.0"))
        waitUntil { !model.isWaiting() }
        assertEquals("${Link.REPORT.address}&device=SM-S948B%2C%20Android%2016&app_version=1.0.0", model.opened())
        assertEquals(listOf("https://yamakoglu.com/r/swfs-report"), asked)
    }

    private fun answerWithRelease(page: String) {
        gitHub = { ByteArrayInputStream("""[{"tag_name": "v9.9.9", "prerelease": false, "body_html": "", "assets": [{"browser_download_url": "$page"}]}]""".toByteArray()) }
    }

    private fun MainViewModel.finishCheck() = waitUntil { updateCheck != UpdateCheck.RUNNING }

    /** The owner's rule: whatever the app wants from GitHub, it asks the server first where that is. */
    @Test fun `the check at the start asks the server before GitHub`() {
        WallpaperSettings(app).checksUpdates = true
        for (answer in listOf({ Link.UPDATES.address }, { null }, offline)) {
            asked.clear()
            server = answer
            MainViewModel(app).finishCheck()
            assertEquals(listOf("https://yamakoglu.com/r/swfs-updates", Link.UPDATES.address), asked)
        }
    }

    /** So nothing can go around the server. */
    @Test fun `no other part of the app knows an address`() {
        val files = File("src/main").walk().filter { it.extension in listOf("kt", "java", "xml") }
        val address = Regex("https?://(?!www\\.gnu\\.org/licenses|schemas\\.android\\.com)\\w")
        val found = files.filter { file -> address in file.readText() }.map { it.name }.toSortedSet()
        assertEquals(sortedSetOf("Link.kt", "SuperWallpaper.kt", "Updates.kt"), found)
    }

    @Test fun `updates come from a new address only after the user confirmed it`() {
        WallpaperSettings(app).checksUpdates = true
        val moved = "https://api.github.com/repos/somebody/new-place/releases?per_page=100"
        val apk = "https://github.com/somebody/new-place/releases/download/v9.9.9/app.apk"
        server = { moved }
        answerWithRelease(apk)
        val model = MainViewModel(app)
        waitUntil { model.move != null }
        assertEquals(listOf("https://yamakoglu.com/r/swfs-updates"), asked) // GitHub has to wait
        // People see the page of the releases, not what the app reads.
        assertEquals("https://github.com/huseyinymk/super-wallpapers-for-samsung/releases", model.move!!.expected)
        assertEquals("https://github.com/somebody/new-place/releases", model.move!!.address)
        model.move!!.answer(true)
        model.finishCheck()
        assertEquals(moved, asked.last())
        assertEquals(apk, model.update!!.apk)

        val next = MainViewModel(app)
        next.finishCheck()
        assertNull(next.move)
        assertNotNull(next.update)
    }

    @Test fun `without the consent updates come from the known address, and only the button asks again`() {
        WallpaperSettings(app).checksUpdates = true
        server = { "https://api.github.com/repos/somebody/else/releases" }
        gitHub = { ByteArrayInputStream("[]".toByteArray()) }
        val model = MainViewModel(app)
        waitUntil { model.move != null }
        model.move!!.answer(false)
        model.finishCheck()
        assertNull(model.move)
        assertEquals(Link.UPDATES.address, asked.last())

        val next = MainViewModel(app)
        next.finishCheck()
        assertNull(next.move)
        assertEquals(Link.UPDATES.address, asked.last())
        next.checkUpdates()
        waitUntil { next.move != null }
        next.move!!.answer(false)
        next.finishCheck()
        assertEquals(UpdateCheck.DONE, next.updateCheck)

        server = { "https://api.github.com/repos/somebody/third/releases" } // another one is a new question
        val last = MainViewModel(app)
        waitUntil { last.move != null }
    }

    /** After a move all links are new. The refusal of one replaced that of the other, and the start asked again. */
    @Test fun `refusing another link does not bring back the question at the start`() {
        WallpaperSettings(app).checksUpdates = true
        server = { "https://example.org/updates" }
        val model = MainViewModel(app)
        waitUntil { model.move != null }
        model.answer(false)
        model.finishCheck()
        server = { "https://example.org/source" }
        model.tap(Link.SOURCE)
        model.answer(false)

        server = { "https://example.org/updates" }
        val next = MainViewModel(app)
        waitUntil { next.move != null || next.updateCheck != UpdateCheck.RUNNING }
        assertNull(next.move)
    }

    @Test fun `two links that moved are asked about one after the other`() {
        WallpaperSettings(app).checksUpdates = true
        server = { "https://example.org/" }
        val model = MainViewModel(app)
        waitUntil { model.move != null }
        val first = model.move
        model.open(Link.SOURCE)
        waitUntil { asked.size == 2 }
        Thread.sleep(100)
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        assertEquals(first, model.move)
        first!!.answer(false)
        waitUntil { model.move != null && model.move != first }
        assertEquals(Link.SOURCE.address, model.move!!.expected)
        assertEquals("https://example.org/", model.answer(true))
    }
}

/** An answer of the developer's server. */
private class Redirect(url: URL, private val target: () -> String?) : Connection(url, { throw IOException("nothing to read") }) {
    override fun getResponseCode(): Int {
        assertFalse(instanceFollowRedirects)
        return if (target() == null) 404 else 302
    }

    override fun getHeaderField(name: String) = if (name == "Location") target() else null
}

open class Connection(url: URL, private val answer: () -> InputStream) : HttpsURLConnection(url) {
    override fun getInputStream() = answer()
    override fun connect() = Unit
    override fun disconnect() = Unit
    override fun usingProxy() = false
    override fun getCipherSuite() = ""
    override fun getLocalCertificates() = emptyArray<Certificate>()
    override fun getServerCertificates() = emptyArray<Certificate>()
}
