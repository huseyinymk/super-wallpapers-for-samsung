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

import android.content.pm.PackageInfo
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Settings
import android.view.Display
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import com.samsung.android.feature.SemFloatingFeature
import io.github.samsungsuperwallpapers.xposed.AodModule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class MainViewModelTest {
    private val app = getApplicationContext<android.app.Application>()

    @Before fun setUp() {
        System.setProperty("https.proxyHost", "127.0.0.1") // no update check on the real GitHub
        System.setProperty("https.proxyPort", "9")
        ShadowBuild.setManufacturer("samsung")
    }

    @After fun tearDown() {
        RootAod.isEnabled = false
        SemFloatingFeature.table.clear()
    }

    @Test fun `a module that is already enabled in Vector needs a restart, not root`() {
        val model = MainViewModel(app)
        assertTrue(model.offersRootAod)
        assertFalse(model.needsRestart)

        RootAod.isEnabled = true // the user did it in Vector and comes back
        assertFalse(model.offersRootAod)
        assertTrue(model.needsRestart)

        model.postponeRestart()
        assertFalse(model.needsRestart)
        model.switchRootAod(true)
        assertTrue(model.needsRestart)
    }

    @Test fun `a module that was disabled in Vector needs a restart, not root`() {
        val model = MainViewModel(app)
        assertFalse(model.needsRestart)
        model.switchRootAod(false)
        assertTrue(model.needsRestart)
    }

    @Test fun `a restart that did not help is not asked for at every start`() {
        RootAod.isEnabled = true
        startPhone(1)
        MainViewModel(app).postponeRestart()
        assertTrue("same start of the phone", MainViewModel(app).needsRestart)

        startPhone(2)
        val model = MainViewModel(app)
        assertFalse(model.needsRestart)
        model.switchRootAod(true)
        assertTrue(model.needsRestart)
    }

    @Test fun `after it was switched off, the module can ask for a restart again`() {
        startPhone(1)
        MainViewModel(app).run {
            switchRootAod(false)
            postponeRestart()
        }
        startPhone(2)
        RootAod.isEnabled = true // much later, by the user in Vector
        assertTrue(MainViewModel(app).needsRestart)
    }

    private fun startPhone(count: Int) = Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, count)

    private fun grant(permission: String) = shadowOf(app.packageManager).installPackage(
        PackageInfo().apply {
            packageName = app.packageName
            requestedPermissions = arrayOf(permission)
            requestedPermissionsFlags = intArrayOf(PackageInfo.REQUESTED_PERMISSION_GRANTED)
        },
    )

    /** With both, One UI would treat the wallpaper in two ways at once. */
    @Test fun `wallpapers are made for Android's way only where the module goes it`() {
        assertFalse(MainViewModel(app).usesAmbientMode)
        grant(AodModule.SAMSUNGS_WAY)
        MainViewModel(app).run {
            assertTrue(hasAodModule)
            assertFalse(usesAmbientMode)
            assertFalse(offersRootAod)
        }
        grant(AodModule.AMBIENT_WALLPAPER)
        MainViewModel(app).run {
            assertTrue(hasAodModule)
            assertTrue(usesAmbientMode)
        }
    }

    @Test fun `the module does nothing on a phone that needs no help`() {
        grant(AodModule.AMBIENT_WALLPAPER)
        assertTrue(MainViewModel(app).hasAodModule)
        SemFloatingFeature.table["SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_FULLSCREEN"] = 1
        MainViewModel(app).run {
            assertTrue(hasWallpaperOnAod)
            assertFalse(hasAodModule)
        }
    }

    /**
     * An update to One UI 6.1 or newer writes it when the module has switched Samsung's feature on. The app then took the
     * phone for one that needs no help, and its switch for the module was gone.
     */
    @Test fun `Samsung's setting alone does not mean that the phone can do it by itself`() {
        SemFloatingFeature.table["SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_FULLSCREEN"] = 0
        Settings.System.putInt(app.contentResolver, "aod_show_lockscreen_wallpaper", 1)
        MainViewModel(app).run {
            assertFalse(hasWallpaperOnAod)
            assertTrue(offersRootAod)
        }
        grant(AodModule.SAMSUNGS_WAY)
        assertTrue(MainViewModel(app).hasAodModule)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-640dpi") // 1440 pixels
    fun `only limits below the phone can be chosen`() {
        val model = MainViewModel(app)
        assertEquals(1440, model.resolution.phone)
        assertEquals(listOf(1080, 720), model.resolution.lower)
        assertEquals("a display of 60 Hz", listOf(30), model.refreshRate.lower)

        model.chooseResolution(1080)
        assertEquals(1080, model.resolution.chosen)
        assertEquals(1080, WallpaperSettings(app).resolution)
    }

    @Test fun `the highest refresh rate counts, not the one of a resting display`() {
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        fun showAt(rate: Float) {
            shadowOf(display).setRefreshRate(rate)
            ShadowDisplayManager.changeDisplay(Display.DEFAULT_DISPLAY, "+") // tells the listeners
            ShadowLooper.idleMainLooper()
        }
        showAt(60f)
        val model = MainViewModel(app)
        assertEquals(60, model.refreshRate.phone)
        showAt(120f)
        showAt(60f)
        assertEquals(120, model.refreshRate.phone)
    }

    @Test fun `installed wallpapers come first, the newest one before the others`() {
        for ((index, wallpaper) in listOf(SuperWallpaper.MARS, SuperWallpaper.SNOWMOUNTAIN, SuperWallpaper.GEOMETRY).withIndex()) {
            val packages = shadowOf(app.packageManager)
            packages.installPackage(PackageInfo().apply { packageName = wallpaper.packageName })
            packages.getInternalMutablePackageInfo(wallpaper.packageName).firstInstallTime = index + 1L
        }
        val model = MainViewModel(app)
        model.refresh()
        waitUntil { model.items.isNotEmpty() }

        val expected = listOf("GEOMETRY", "SNOWMOUNTAIN", "MARS", "EARTH", "MOON", "SATURN", "FLYME")
        assertEquals(expected, model.items.map { it.wallpaper.name })
    }

    private fun waitUntil(isDone: () -> Boolean) = repeat(100) {
        if (!isDone()) Thread.sleep(50)
        ShadowLooper.idleMainLooper()
    }

    /** The second message once took the place of the first one, which nobody could read. */
    @Test fun `every file that fails has its own message`() {
        val files = listOf("first", "second").map { Uri.parse("content://files/$it") }
        for (file in files) shadowOf(app.contentResolver).registerInputStream(file, ByteArrayInputStream(ByteArray(10)))
        val model = MainViewModel(app)
        model.addFiles(files)
        waitUntil { model.busy == null }

        for (file in files) {
            assertEquals("$file", R.string.error_not_supported, model.message?.text)
            val shown = model.message!!
            repeat(2) { model.close(shown) } // a double tap once closed the next one too
        }
        assertNull(model.message)
    }
}
