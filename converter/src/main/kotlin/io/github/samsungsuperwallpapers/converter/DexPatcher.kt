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
import java.security.MessageDigest
import java.util.zip.Adler32

/** Changes compiled classes in place, always by something of the same length, so that no offset changes. */
internal object DexPatcher {
    private val RENAMES = mapOf("Secure" to "Securf", "System" to "Systen", "Global" to "Globam")
        .map { (old, new) -> "Landroid/provider/Settings\$$old;" to "Landroid/provider/Settings\$$new;" }

    private val GROUP = Regex("\\$\\{(\\w+)\\}")
    private const val MAX_ARGUMENTS = 3

    /**
     * Sends a wallpaper's settings calls to the shim classes by renaming three types in the string table.
     *
     * @return how many types were renamed
     */
    fun redirectSettings(dex: ByteArray) = RENAMES.count { (old, new) -> renameType(dex, old, new) }

    /** Lets Meizu's wallpapers draw through the shim's `GLSurfaceViex`. */
    fun redirectDrawing(dex: ByteArray) = renameType(dex, "Landroid/opengl/GLSurfaceView;", "Landroid/opengl/GLSurfaceViex;")

    /** Every [new] name must be as long as the [old] one and sort directly after it, so that the table stays in order. */
    private fun renameType(dex: ByteArray, old: String, new: String): Boolean {
        val data = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val count = data.getInt(0x38)
        val index = (0 until count).find { isText(dex, data, it, old) } ?: return false
        if (index + 1 < count && isText(dex, data, index + 1, new)) {
            throw ConversionException(ConversionException.Reason.UNSUPPORTED_VERSION) // the name is already taken
        }
        isText(dex, data, index, old) // moves to the text
        new.toByteArray().copyInto(dex, data.position())
        updateChecksums(dex, data)
        return true
    }

    /**
     * Replaces the one place in the code of [method] that looks like [old], and does nothing if there is not exactly one.
     * Both are hexadecimal; [new] may take over groups of [old], as "${name}", and call methods with up to
     * [MAX_ARGUMENTS] arguments.
     */
    fun replaceCode(dex: ByteArray, type: String, method: String, old: Regex, new: String): Boolean {
        val data = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val start = codeOf(dex, data, type, method) ?: return false
        val code = dex.copyOfRange(start + 16, start + 16 + 2 * data.getInt(start + 12)).toHexString()
        // An instruction starts at every second byte.
        val place = old.findAll(code).filter { it.range.first % 4 == 0 }.singleOrNull() ?: return false
        val instructions = new.replace(GROUP) { place.groups[it.groupValues[1]]!!.value }
        instructions.hexToByteArray().copyInto(dex, start + 16 + place.range.first / 2)
        data.putShort(start + 4, maxOf(data.getShort(start + 4).toInt(), MAX_ARGUMENTS).toShort())
        updateChecksums(dex, data)
        return true
    }

    /**
     * The number by which the code in [dex] calls a method, in hexadecimal as instructions have it, or null if it never
     * does. [shorty] is the method's short signature: one letter for the result and one for each parameter.
     */
    fun methodNumber(dex: ByteArray, type: String, method: String, shorty: String): String? {
        val data = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        fun unsigned(offset: Int) = data.getShort(offset).toInt() and 0xffff
        val methods = data.getInt(0x5c)
        val number = (0 until data.getInt(0x58)).find {
            val entry = methods + 8 * it
            isText(dex, data, data.getInt(entry + 4), method) &&
                isText(dex, data, data.getInt(data.getInt(0x44) + 4 * unsigned(entry)), type) &&
                isText(dex, data, data.getInt(data.getInt(0x4c) + 12 * unsigned(entry + 2)), shorty)
        } ?: return null
        return byteArrayOf(number.toByte(), (number shr 8).toByte()).toHexString()
    }

    /** Whether the string with this number is [text]. */
    private fun isText(dex: ByteArray, data: ByteBuffer, index: Int, text: String): Boolean {
        data.position(data.getInt(data.getInt(0x3c) + 4 * index))
        data.number() // its length
        return dex.hasAt(data.position(), "$text\u0000".toByteArray())
    }

    /** The offset of the first method with this name that has code. */
    private fun codeOf(dex: ByteArray, data: ByteBuffer, type: String, method: String): Int? {
        val classes = data.getInt(0x64)
        val found = (0 until data.getInt(0x60)).map { classes + 32 * it }
            .find { isText(dex, data, data.getInt(data.getInt(0x44) + 4 * data.getInt(it)), type) } ?: return null
        data.position(data.getInt(found + 24).takeIf { it != 0 } ?: return null)
        val (staticFields, fields, directMethods, methods) = List(4) { data.number() }
        repeat(2 * (staticFields + fields)) { data.number() }
        for (count in listOf(directMethods, methods)) {
            var index = 0
            repeat(count) {
                index += data.number()
                data.number() // public, final and so on
                val code = data.number()
                val next = data.position()
                if (code != 0 && isText(dex, data, data.getInt(data.getInt(0x5c) + 8 * index + 4), method)) return code
                data.position(next)
            }
        }
        return null
    }

    private fun ByteArray.hasAt(offset: Int, expected: ByteArray) =
        offset + expected.size <= size && expected.indices.all { this[offset + it] == expected[it] }

    private fun updateChecksums(dex: ByteArray, data: ByteBuffer) {
        MessageDigest.getInstance("SHA-1").run {
            update(dex, 32, dex.size - 32)
            digest(dex, 12, 20)
        }
        data.putInt(8, Adler32().apply { update(dex, 12, dex.size - 12) }.value.toInt())
    }
}

/** Reads a number of one to five bytes, as they are common in DEX files. */
internal fun ByteBuffer.number(): Int {
    var value = 0
    var shift = 0
    do {
        val byte = get().toInt()
        value = value or (byte and 0x7f shl shift)
        shift += 7
    } while (byte < 0)
    return value
}
