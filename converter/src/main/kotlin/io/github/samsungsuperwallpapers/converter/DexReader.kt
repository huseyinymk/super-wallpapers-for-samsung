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

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Finds a compiled class by what it looks like, because in Samsung's apps the names are scrambled and change with every version. */
object DexReader {
    private const val STATIC = 0x8
    private const val FINAL = 0x10

    /**
     * The name of the only class in [dex] whose fields have exactly these [types], in any order, or null if there is not
     * exactly one. The types are written as in DEX files, such as `I` or `Landroid/graphics/Rect;`. All fields have to be
     * static; constants do not count.
     */
    fun findClass(dex: ByteArray, types: List<String>): String? {
        val data = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        fun type(number: Int): String {
            data.position(data.getInt(data.getInt(0x3c) + 4 * data.getInt(data.getInt(0x44) + 4 * number)))
            val length = data.number()
            return String(dex, data.position(), length, Charsets.ISO_8859_1) // only plain letters count here
        }

        fun hasTypes(description: Int): Boolean {
            if (description == 0) return false
            data.position(description)
            val (staticFields, objectFields) = List(4) { data.number() } // and two kinds of methods
            if (objectFields != 0 || staticFields < types.size) return false
            var number = 0
            val variables = List(staticFields) {
                number += data.number()
                number.takeIf { data.number() and (STATIC or FINAL) == STATIC }
            }.filterNotNull()
            if (variables.size != types.size) return false
            return variables.map { type(data.getShort(data.getInt(0x54) + 8 * it + 2).toInt() and 0xffff) }.sorted() == types.sorted()
        }

        val classes = data.getInt(0x64)
        return (0 until data.getInt(0x60)).map { classes + 32 * it }.filter { hasTypes(data.getInt(it + 24)) }
            .singleOrNull()?.let { type(data.getInt(it)).removeSurrounding("L", ";").replace('/', '.') }
    }
}
