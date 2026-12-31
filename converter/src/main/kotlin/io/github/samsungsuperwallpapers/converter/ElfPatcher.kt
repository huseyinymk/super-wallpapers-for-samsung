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

/** Changes which libraries a native library (64-bit ELF) needs, or looks for while it runs. */
internal object ElfPatcher {
    private const val HEADER = 64
    private const val MAGIC = 0x464c457f // "ELF" after a 127
    private const val DYNAMIC = 2
    private const val LOAD = 1
    private const val NEEDED = 1L
    private const val STRINGS = 5L

    /** Replaces the needed library [old] by [new], which has as many letters. Returns whether [elf] needed it. */
    fun replaceNeeded(elf: ByteArray, old: String, new: String): Boolean {
        require(old.length == new.length)
        val data = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
        if (elf.size < HEADER || data.getInt(0) != MAGIC) return false
        val segments = data.getLong(0x20).toInt()
        val all = (0 until data.getShort(0x38)).map { segments + it * data.getShort(0x36) }
        val dynamic = data.getLong((all.find { data.getInt(it) == DYNAMIC } ?: return false) + 8).toInt()
        val entries = generateSequence(dynamic) { it + 16 }.map { data.getLong(it) to data.getLong(it + 8) }.takeWhile { it.first != 0L }.toList()
        val address = entries.first { it.first == STRINGS }.second
        val segment = all.first { data.getInt(it) == LOAD && address in data.getLong(it + 16) until data.getLong(it + 16) + data.getLong(it + 32) }
        val strings = (address - data.getLong(segment + 16) + data.getLong(segment + 8)).toInt()
        val place = entries.filter { it.first == NEEDED }.map { strings + it.second.toInt() }
            .find { String(elf, it, old.length + 1, Charsets.US_ASCII) == "$old\u0000" } ?: return false
        new.toByteArray(Charsets.US_ASCII).copyInto(elf, place)
        return true
    }

    /** Replaces the one text [old] by [new], which has as many letters. Returns whether there was exactly one. */
    fun replaceText(elf: ByteArray, old: String, new: String): Boolean {
        require(old.length == new.length)
        val (wanted, other) = listOf(old, new).map { "\u0000$it\u0000".toByteArray(Charsets.US_ASCII) }
        var place = -1
        for (at in 0..elf.size - wanted.size) {
            // The first letter alone rules out most places; the zero before it is everywhere.
            if (elf[at + 1] != wanted[1] || !wanted.indices.all { elf[at + it] == wanted[it] }) continue
            if (place >= 0) return false
            place = at
        }
        if (place < 0) return false
        other.copyInto(elf, place)
        return true
    }
}
