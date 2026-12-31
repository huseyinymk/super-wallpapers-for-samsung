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

package io.github.samsungsuperwallpapers.converter

import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.tools.ToolProvider

class DexReaderTest {
    @get:Rule val folder = TemporaryFolder()

    private val wanted = listOf("I", "Landroid/graphics/Rect;", "Landroid/graphics/Rect;")

    /** As in Samsung's AOD app, once with its real names and constants (One UI 4.1) and once scrambled (5.0 to 8). */
    @Test fun `a class is found by its fields, whatever their names and order`() {
        assertEquals("a.Clear", DexReader.findClass(dex("Clear" to "static final int NONE = 0; static final String TAG = NONE + \"x\"; static Rect all, some; static int why;"), wanted))
        assertEquals("a.X", DexReader.findClass(dex("X" to "public static int a; public static Rect b, c;"), wanted))
    }

    @Test fun `similar classes do not count`() = assertNull(
        DexReader.findClass(
            dex(
                "None" to "",
                "Fewer" to "static int a; static Rect b;",
                "More" to "static int a; static Rect b, c, d;",
                "Other" to "static long a; static Rect b, c;",
                "Object" to "static int a; static Rect b, c; int d;",
                "Constant" to "static final int a = 1; static Rect b, c;",
            ),
            wanted,
        ),
    )

    @Test fun `two of them are as bad as none`() =
        assertNull(DexReader.findClass(dex("A" to "static int a; static Rect b, c;", "B" to "static int a; static Rect b, c;"), wanted))

    private fun dex(vararg classes: Pair<String, String>): ByteArray {
        val root = folder.newFolder()
        val sources = classes.map { (name, fields) -> root.resolve("$name.java").apply { writeText("package a; import android.graphics.Rect; class $name { $fields }") } } +
            root.resolve("Rect.java").apply { writeText("package android.graphics; public class Rect {}") }
        val compiled = root.resolve("out").apply { mkdir() }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "11", "-d", compiled.path, *sources.map { it.path }.toTypedArray()))
        val files = compiled.walk().filter { it.isFile }.map { it.toPath() }.toList()
        D8.run(D8Command.builder().addProgramFiles(files).setMinApiLevel(30).setDisableDesugaring(true).setOutput(root.toPath(), OutputMode.DexIndexed).build())
        return root.resolve("classes.dex").readBytes()
    }
}
