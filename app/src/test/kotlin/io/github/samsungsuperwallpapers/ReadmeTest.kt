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

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The README and its translations. */
class ReadmeTest {
    private val english = File("../README.md").readText()
    private val translations = File("../docs/i18n").listFiles()!!.associate { it.name to it.readText() }

    @Test fun `every translation has the links, files and commands of the English text`() {
        assertEquals(AppLanguage.TAGS.size - 1, translations.size)
        for ((name, text) in translations) assertEquals(name, linksAndCode(english, "en"), linksAndCode(text, name.split('.')[1]))
    }

    /** The cover of the video has the [language] of the text in its name. */
    private fun linksAndCode(text: String, language: String) = Regex("""]\([^)\s]+\)|(href|src|srcset)="[^"]+"|`[^`\n]+`""")
        .findAll(text.replace("../../", "").replace(".$language.webp", ".webp")).map { it.value }.filter { "README" !in it }.sorted().toList()

    /** GitHub takes the direction of a line from its first letter, and would show the whole line from right to left. */
    @Test fun `no line of the languages starts with one that is written from right to left`() {
        val fromTheRight = listOf(Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC)
        for ((name, text) in translations + ("README.md" to english)) {
            val lines = text.lines().filter { it.startsWith("  <p>") && "README." in it }.map { it.replace(Regex("<[^>]+>"), "").trim() }
            assertEquals(name, 3, lines.size)
            assertEquals(name, emptyList<String>(), lines.filter { Character.getDirectionality(it.first()) in fromTheRight })
        }
    }

    /** GitHub shows the stars of "**（APK）**を" instead of bold letters, because a letter follows the bracket. */
    @Test fun `no stars stay visible`() {
        val wrong = (translations + ("README.md" to english)).flatMap { (name, text) ->
            text.lines().flatMap { line ->
                Regex("""\*\*(.+?)\*\*""").findAll(line).filter { bold ->
                    val (first, last) = bold.groupValues[1].let { it.first() to it.last() }
                    isStray(first, line.getOrNull(bold.range.first - 1)) || isStray(last, line.getOrNull(bold.range.last + 1))
                }.map { "$name: ${it.value}" }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `the legal notices end with the page about privacy, and that names both servers the app asks`() {
        for ((name, text) in translations + ("README.md" to english)) {
            assertTrue(name, "PRIVACY.md)" in text.substringAfter("<a id=\"legal-notices\">").substringAfterLast("\n### "))
        }
        val page = File("../PRIVACY.md").readText()
        for (server in listOf("yamakoglu.com", "GitHub")) assertTrue(server, server in page)
    }

    /** The format of keepachangelog.com. The release on GitHub takes its text from here. */
    @Test fun `the changelog has a dated section for this version, and only the usual groups`() {
        val changelog = File("../CHANGELOG.md").readLines()
        val version = Regex("""val version = "(.+)"""").find(File("build.gradle.kts").readText())!!.groupValues[1]
        val newest = changelog.first { it.startsWith("## ") }
        assertTrue(newest, Regex("""## \[${Regex.escape(version)}] - \d{4}-\d{2}-\d{2}""").matches(newest))
        val groups = changelog.filter { it.startsWith("### ") }.map { it.drop(4) }
        assertTrue("$groups", groups.isNotEmpty())
        assertEquals(emptyList<String>(), groups - setOf("Added", "Changed", "Deprecated", "Removed", "Fixed", "Security"))
    }

    private fun isStray(inside: Char, outside: Char?) =
        outside != null && isSign(inside) && !outside.isWhitespace() && !isSign(outside)

    private fun isSign(char: Char) = Regex("""[\p{P}\p{S}]""").matches(char.toString())
}
