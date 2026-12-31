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
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPackageInstaller.ShadowSession

/** No internet, no space, no permission, and a user who says no: the app has to say what happened, and must not close. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [InstallerSession::class])
class BadConditionsTest {
    private val app = getApplicationContext<Application>()
    private val release = Release("9.9.9", "", "${Link.SOURCE.address}/releases/download/v9.9.9/app.apk")
    private val offline: (String) -> InputStream = { throw IOException("offline") }
    private var gitHub = offline
    private val connect = Updates.connect

    @Before fun setUp() {
        Updates.connect = { url ->
            Connection(url) { if (url.host == "yamakoglu.com") throw IOException("offline") else gitHub(url.toString()) }
        }
        InstallerSession.answer = PackageInstaller.STATUS_SUCCESS
        InstallerSession.failure = null
        InstallerSession.isCommitted = false
    }

    @After fun tearDown() {
        Updates.connect = connect
    }

    private fun waitUntil(isDone: () -> Boolean) {
        repeat(100) {
            ShadowLooper.idleMainLooper()
            if (isDone()) return
            Thread.sleep(50)
        }
        throw AssertionError("Still waiting")
    }

    private fun model() = MainViewModel(app).also { model -> waitUntil { model.updateCheck != UpdateCheck.RUNNING } }

    private fun MainViewModel.finish(work: MainViewModel.() -> Unit): Int? {
        work()
        waitUntil { busy == null }
        return message?.text
    }

    @Test fun `without internet the app is quiet at the start and says it when the user asks`() {
        val model = model()
        assertEquals(UpdateCheck.NOT_YET, model.updateCheck)
        model.checkUpdates()
        waitUntil { model.updateCheck != UpdateCheck.RUNNING }
        assertEquals(UpdateCheck.FAILED, model.updateCheck)
        assertNull(model.message)
    }

    @Test fun `an answer that is not GitHub's counts as no internet`() {
        gitHub = { ByteArrayInputStream("<html>Sign in to this Wi-Fi</html>".toByteArray()) }
        val model = model()
        model.checkUpdates()
        waitUntil { model.updateCheck != UpdateCheck.RUNNING }
        assertEquals(UpdateCheck.FAILED, model.updateCheck)
    }

    @Test fun `the check at the start can be switched off, the button still works`() {
        var questions = 0
        gitHub = {
            questions++
            ByteArrayInputStream("[]".toByteArray())
        }
        model().switchUpdateCheck(false)
        assertEquals(1, questions)
        val model = model()
        assertFalse(model.checksUpdates)
        assertEquals(1, questions)
        model.checkUpdates()
        waitUntil { model.updateCheck == UpdateCheck.DONE }
        assertEquals(2, questions)
        model.switchUpdateCheck(true)
        model()
        assertEquals(3, questions)
    }

    @Test fun `an update is found, downloaded and handed to Android`() {
        gitHub = { url ->
            val answer = if (url == release.apk) "APK" else """[{"tag_name": "v9.9.9", "prerelease": false, "body_html": "", "assets": [
                {"browser_download_url": "${release.apk.replace("app.apk", "mapping.txt")}"}, {"browser_download_url": "${release.apk}"}]}]"""
            ByteArrayInputStream(answer.toByteArray())
        }
        val model = model()
        assertTrue(model.showsUpdate)
        assertNull(model.finish { upgrade(model.update!!) })
        assertEquals("APK", InstallerSession.written)
    }

    @Test fun `an update that breaks off is not installed`() {
        gitHub = {
            object : InputStream() {
                private var left = 100
                override fun read() = if (left-- > 0) 1 else throw IOException("connection lost")
            }
        }
        InstallerSession.written = ""
        assertEquals(R.string.error_update, MainViewModel(app).finish { upgrade(release) })
        assertEquals("", InstallerSession.written)
    }

    @Test fun `the user reads why Android did not install it`() {
        gitHub = { ByteArrayInputStream("APK".toByteArray()) }
        val texts = mapOf(
            PackageInstaller.STATUS_FAILURE_ABORTED to null, // the user said no and knows it
            PackageInstaller.STATUS_FAILURE_BLOCKED to R.string.error_blocked,
            PackageInstaller.STATUS_FAILURE_STORAGE to R.string.error_storage,
            PackageInstaller.STATUS_FAILURE_INVALID to R.string.error_install,
        )
        for ((status, text) in texts) {
            InstallerSession.answer = status
            assertEquals("$status", text, MainViewModel(app).finish { upgrade(release) })
        }
    }

    /** One UI 4.1 answers nothing when Play Protect scans for longer than 17 seconds. The app then said "Installing" for ever. */
    @Test fun `an installation that Android forgets ends with a message`() {
        gitHub = { ByteArrayInputStream("APK".toByteArray()) }
        InstallerSession.answer = null
        val model = MainViewModel(app)
        model.upgrade(release)
        waitUntil { model.busy == R.string.installing && InstallerSession.isCommitted }
        ShadowLooper.idleMainLooper(10, TimeUnit.MINUTES) // a question of Android or Play Protect is in front and waits for the user
        assertEquals(R.string.installing, model.busy)

        model.isInFront.value = true
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS)
        model.isInFront.value = false // the next question
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS)
        model.isInFront.value = true
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS)
        assertEquals(R.string.installing, model.busy)
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS)
        waitUntil { model.busy == null }
        assertEquals(R.string.error_no_answer, model.message?.text)

        InstallerSession.answer = PackageInstaller.STATUS_SUCCESS // and the next try works
        model.close(model.message!!)
        assertNull(model.finish { upgrade(release) })
    }

    /** What had been written stayed on the full phone until the next installation. */
    @Test fun `an installation that finds no space leaves nothing behind`() {
        gitHub = { ByteArrayInputStream("APK".toByteArray()) }
        InstallerSession.failure = IOException("No space left on device")
        assertEquals(R.string.error_storage, MainViewModel(app).finish { upgrade(release) })
        assertEquals(emptyList<Any>(), app.packageManager.packageInstaller.mySessions)
    }

    /** Such as a phone of a company that does not allow new apps. */
    @Test fun `a phone that forbids installations gets a message`() {
        gitHub = { ByteArrayInputStream("APK".toByteArray()) }
        InstallerSession.failure = SecurityException("User restriction prevents installing")
        assertEquals(R.string.error_blocked, MainViewModel(app).finish { upgrade(release) })
        assertEquals(emptyList<Any>(), app.packageManager.packageInstaller.mySessions)
    }

    /** Such as a file in a cloud without internet, or one that was moved after it was picked. The app once closed. */
    @Test fun `a file that cannot be read gets a message`() {
        Robolectric.setupContentProvider(ClosedFiles::class.java, "closed")
        assertEquals(R.string.error_storage, model().finish { addFiles(listOf(Uri.parse("content://closed/file"))) })
    }

    /** There is no Android Keystore here, as on a phone whose keystore does not answer. The app once closed. */
    @Test fun `without the signing key there is a message`() {
        val mars = ApplicationInfo().apply { sourceDir = "/data/app/mars/base.apk" }
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = SuperWallpaper.MARS.packageName
            applicationInfo = mars
            signingInfo = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(Signature("00"))) }
        })
        val model = model()
        assertEquals(R.string.error_unexpected, model.finish { convertInstalled(SuperWallpaper.MARS) })
        waitUntil { model.items.isNotEmpty() } // the screen asks for the key too
    }

    @Test fun `without the permission to install, the app asks for it first`() {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        assertFalse(model().mayInstall)
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        assertTrue(model().mayInstall)
    }
}

/** Answers what the test wants instead of asking the user. */
@Implements(PackageInstaller.Session::class)
class InstallerSession : ShadowSession() {
    @Implementation override fun openWrite(name: String, offset: Long, length: Long) = object : OutputStream() {
        init {
            written = ""
        }

        override fun write(byte: Int) {
            failure?.let { throw it }
            written += byte.toChar()
        }
    }

    @Implementation override fun fsync(out: OutputStream) = Unit

    @Implementation override fun commit(receiver: IntentSender) {
        isCommitted = true
        receiver.sendIntent(getApplicationContext(), 0, Intent().putExtra(PackageInstaller.EXTRA_STATUS, answer ?: return), null, null)
    }

    companion object {
        var isCommitted = false

        /** Null for none at all. */
        var answer: Int? = 0
        var failure: Exception? = null
        var written = ""
    }
}

/** A provider of files that refuses everything. */
class ClosedFiles : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = null
    override fun openFile(uri: Uri, mode: String) = throw SecurityException("closed")
    override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?) = throw SecurityException("closed")
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun update(uri: Uri, values: ContentValues?, where: String?, arguments: Array<String>?) = 0
    override fun delete(uri: Uri, where: String?, arguments: Array<String>?) = 0
}
