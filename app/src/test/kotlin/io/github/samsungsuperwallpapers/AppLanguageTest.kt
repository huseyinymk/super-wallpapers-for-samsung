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
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers.setStaticField
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
class AppLanguageTest {
    private val app = getApplicationContext<Application>()
    private val phone = app.getSystemService(LocaleManager::class.java)
    private val resources = File("src/main/res")

    private fun parse(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resources, path))

    /** The texts of a language by name; those that stay English are left out. */
    private fun texts(folder: String): Map<String, String> {
        val nodes = parse("$folder/strings.xml").getElementsByTagName("string")
        return (0 until nodes.length).map(nodes::item)
            .filter { it.attributes.getNamedItem("translatable") == null }
            .associate { it.attributes.getNamedItem("name").nodeValue to it.textContent }
    }

    /** Android still has the old codes for Indonesian and Hebrew. The Brazilian texts are for everybody who speaks Portuguese. */
    private fun folder(tag: String) = "values-" + tag.replace("id", "in").replace("he", "iw").replace("pt-BR", "pt").replace("-", "-r")

    @Test fun `every language can be chosen`() {
        val folders = resources.list()!!.filter { File(resources, "$it/strings.xml").exists() }
        assertEquals((AppLanguage.TAGS - "en").map(::folder).toSet() + "values", folders.toSet())
    }

    /** Both kinds of Chinese once had the same name in the list. */
    @Test fun `every language has a name of its own`() {
        val names = AppLanguage.TAGS.associateWith(AppLanguage::nameOf)
        assertEquals(names.toString(), names.size, names.values.toSet().size)
        assertEquals(listOf("简体中文", "繁體中文", "Português (Brasil)"), listOf("zh-CN", "zh-TW", "pt-BR").map(names::get))
    }

    /** Samsung translates it in all of them, but our texts once had the English name, which nobody finds on such a phone. */
    @Test fun `Auto Blocker has the name that Samsung gives it`() {
        for (tag in AppLanguage.TAGS - "en") {
            assertFalse(tag, "Auto Blocker" in texts(folder(tag)).getValue("error_blocked"))
            assertFalse(tag, "Auto Blocker" in File("../docs/i18n/README.${tag.replace("pt-BR", "pt")}.md").readText())
        }
    }

    /** From Android 13 on the phone's settings have a menu for the language of each app, which shows what this file lists. */
    @Test fun `the phone's own menu offers the same languages`() {
        val locales = parse("xml/locales.xml").getElementsByTagName("locale")
        val tags = (0 until locales.length).map { locales.item(it).attributes.getNamedItem("android:name").nodeValue }
        assertEquals(AppLanguage.TAGS, tags)

        val application = parse("../AndroidManifest.xml").getElementsByTagName("application").item(0)
        assertEquals("@xml/locales", application.attributes.getNamedItem("android:localeConfig")?.nodeValue)
    }

    @Test fun `both menus have the same choice`() {
        assertNull(AppLanguage.chosen(app))
        for (tag in AppLanguage.TAGS) {
            AppLanguage.choose(app, tag)
            assertEquals(tag, phone.applicationLocales.toLanguageTags())
            assertEquals(tag, AppLanguage.chosen(app))
        }
        AppLanguage.choose(app, null)
        assertEquals(LocaleList.getEmptyLocaleList(), phone.applicationLocales)

        // The phone may name more than the language.
        val names = mapOf("zh-Hant-TW" to "zh-TW", "zh-Hans-CN" to "zh-CN", "he-IL" to "he", "in-ID" to "id", "en-GB" to "en", "pt" to "pt-BR")
        for ((theirs, ours) in names) {
            phone.applicationLocales = LocaleList.forLanguageTags(theirs)
            assertEquals(theirs, ours, AppLanguage.chosen(app))
        }
    }

    @Test fun `older phones have no such menu, so the app keeps the choice`() = onAndroid(31) {
        for (tag in AppLanguage.TAGS + null) {
            AppLanguage.choose(app, tag)
            assertEquals(tag, AppLanguage.chosen(app))
        }
        assertEquals(LocaleList.getEmptyLocaleList(), phone.applicationLocales)
    }

    @Test fun `every language has all texts with the same placeholders`() {
        fun placeholders(text: String) = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.sorted().toList()
        val english = texts("values").mapValues { placeholders(it.value) }
        for (tag in AppLanguage.TAGS - "en") assertEquals(tag, english, texts(folder(tag)).mapValues { placeholders(it.value) })
    }
}

/** Lets the app believe that the phone has this version of Android. */
internal fun onAndroid(version: Int, test: () -> Unit) {
    val real = Build.VERSION.SDK_INT
    setStaticField(Build.VERSION::class.java, "SDK_INT", version)
    try {
        test()
    } finally {
        setStaticField(Build.VERSION::class.java, "SDK_INT", real)
    }
}
