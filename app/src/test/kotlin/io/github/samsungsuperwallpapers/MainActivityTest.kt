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

import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class MainActivityTest {
    @Before fun setUp() {
        System.setProperty("https.proxyHost", "127.0.0.1") // no update check on the real GitHub
        System.setProperty("https.proxyPort", "9")
    }

    /**
     * After a new choice Android keeps the window, which only takes over the direction when it is told so. Hebrew once stayed
     * on the left like English, which mixed up its sentences, until the app was started again.
     */
    @Test fun `a language chosen in the app also sets the direction`() = checkDirection {
        RuntimeEnvironment.setQualifiers("+$it") // as the phone does it for this app
    }

    @Test fun `also before Android 13, where the app does it all`() = onAndroid(31) {
        checkDirection { AppLanguage.choose(getApplicationContext(), it) }
    }

    /** There Android only changes the texts, and the numbers stayed as the phone writes them. */
    /** [PackageChanges] waits only while the user sees the app. */
    @Test fun `the app knows whether something is in front of it`() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { activity ->
            val isInFront = ViewModelProvider(activity.get())[MainViewModel::class.java].isInFront
            assertTrue(isInFront.value)
            activity.pause()
            assertFalse(isInFront.value)
            activity.resume()
            assertTrue(isInFront.value)
        }
    }

    @Test fun `before Android 13 numbers follow the language of the app too`() = onAndroid(31) {
        AppLanguage.choose(getApplicationContext(), "tr")
        Robolectric.buildActivity(MainActivity::class.java).create().use { assertEquals("%50", percent(it.get(), 50)) }
    }

    private fun checkDirection(choose: (String) -> Unit) {
        val direction = View::class.java.getMethod("getRawLayoutDirection") // what the window was told
        for (tag in listOf("ar", "en", "fa", "he", "ur")) {
            choose(tag)
            // Before it is shown: a new window finds out the direction by itself then, but one that was kept does not.
            Robolectric.buildActivity(MainActivity::class.java).create().use { activity ->
                val wanted = if (tag == "en") View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
                assertEquals(tag, wanted, direction.invoke(activity.get().window.decorView))
            }
        }
    }
}
