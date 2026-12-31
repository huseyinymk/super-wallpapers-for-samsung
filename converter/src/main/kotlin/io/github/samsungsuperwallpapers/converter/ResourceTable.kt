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

/** Renames the package in a compiled resource table, where its name fills a field of fixed size. */
internal object ResourceTable {
    private const val TABLE_HEADER = 12
    private const val PACKAGE: Short = 0x0200
    private const val NAME_SIZE = 256

    /** Patches [table] in place. */
    fun renamePackage(table: ByteArray, old: String, new: String) {
        val data = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        var offset = TABLE_HEADER
        while (offset + 8 <= table.size) {
            val size = data.getInt(offset + 4)
            require(size >= 8 && size <= table.size - offset) { "Broken resource chunk at $offset" }
            val name = offset + 12
            if (data.getShort(offset) == PACKAGE && String(table, name, NAME_SIZE, Charsets.UTF_16LE).trimEnd('\u0000') == old) {
                new.toByteArray(Charsets.UTF_16LE).copyOf(NAME_SIZE).copyInto(table, name)
            }
            offset += size
        }
    }
}
