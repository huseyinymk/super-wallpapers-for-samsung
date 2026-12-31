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

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Just enough of Android's compiled XML format to read and patch a manifest or a wallpaper descriptor. */
internal class BinaryXml(val bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val chunks = buildList {
        var offset = FILE_HEADER
        while (offset + 8 <= bytes.size) {
            val size = data.getInt(offset + 4)
            require(size >= 8 && size <= bytes.size - offset) { "Broken XML chunk at $offset" }
            add(Chunk(data.getShort(offset).toInt(), offset, size))
            offset += size
        }
    }
    private val attributeIds = chunks.firstOrNull { it.type == RESOURCE_MAP }
        ?.let { map -> IntArray((map.size - 8) / 4) { data.getInt(map.offset + 8 + 4 * it) } } ?: IntArray(0)

    private class Chunk(val type: Int, val offset: Int, val size: Int)

    val strings: List<String> by lazy { List(data.getInt(pool().offset + 8), ::string) }

    /** The value of the first attribute with this resource ID, or null. */
    fun intAttribute(id: Int): Int? = findAttribute(id)?.let { data.getInt(it + 16) }

    /** A copy in which the first attribute with this resource ID is [value]. */
    fun withBoolean(id: Int, value: Boolean): ByteArray = with(requireNotNull(findAttribute(id)), TYPE_BOOLEAN, if (value) -1 else 0)

    /** A copy in which the first attribute with this resource ID is the number [value]. */
    fun withInt(id: Int, value: Int): ByteArray = with(requireNotNull(findAttribute(id)), TYPE_INT, value)

    /** A copy in which the first attribute with this resource ID, if there is one, counts as not set. */
    fun withoutAttribute(id: Int): ByteArray = findAttribute(id)?.let { with(it, TYPE_NULL, 0) } ?: bytes

    private fun with(attribute: Int, type: Byte, value: Int) = bytes.copyOf().also {
        val out = ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(attribute + 8, -1) // no raw text
        out.put(attribute + 15, type)
        out.putInt(attribute + 16, value)
    }

    fun permissions() = names { it.startsWith("uses-permission") }
    fun services() = names { it == "service" }
    fun activities() = names { it.startsWith("activity") }
    fun visiblePackages() = names { it == "package" }

    private fun names(isWanted: (String) -> Boolean): List<String> =
        chunks.filter { it.type == START_ELEMENT && isWanted(tag(it)) }.mapNotNull { name(attributes(it)) }

    /** A copy without the elements that [drop] picks by their tag and `android:name`, and without what is inside them. */
    fun without(drop: (tag: String, name: String?) -> Boolean): BinaryXml {
        val out = ByteArrayOutputStream(bytes.size)
        out.write(bytes, 0, FILE_HEADER)
        var depth = 0 // > 0 while inside a dropped element
        for (chunk in chunks) {
            if (depth == 0 && chunk.type == START_ELEMENT && drop(tag(chunk), name(attributes(chunk)))) depth = 1
            else if (depth > 0 && chunk.type == START_ELEMENT) depth++
            else if (depth > 0 && chunk.type == END_ELEMENT) depth--
            else if (depth == 0) out.write(bytes, chunk.offset, chunk.size)
        }
        return BinaryXml(out.toByteArray().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(4, it.size) })
    }

    /** The text of every `android:label`; empty for a label that is a resource. */
    fun labels(): List<String> = elements().flatten().filter { attributeId(it) == ATTRIBUTE_LABEL }.map { string(data.getInt(it + 8)) }

    /** A copy in which every `android:label` is the fixed text [label], or the one in [services] for a class listed there. */
    fun withLabel(label: String, services: Map<String, String> = emptyMap()): ByteArray {
        val patched = bytes.copyOf()
        val added = mutableListOf<String>()
        ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN).run {
            for (element in elements()) {
                val attribute = element.firstOrNull { attributeId(it) == ATTRIBUTE_LABEL } ?: continue
                added += services[name(element)] ?: label
                val index = strings.size + added.lastIndex
                putInt(attribute + 8, index)
                put(attribute + 15, TYPE_STRING)
                putInt(attribute + 16, index)
            }
        }
        return withStrings(patched, strings + added) // at the end, so that the other indices stay right
    }

    /** A copy of a manifest in which the app has the picture [resource] as its icon. */
    fun withIcon(resource: Int, inPlaceOf: Int) = withAppAttribute(ATTRIBUTE_ICON, "icon", TYPE_REFERENCE, resource, inPlaceOf)

    /** A copy of a manifest that asks Android not to mark the pointers it gives to native code. */
    fun withPlainPointers(inPlaceOf: Int) =
        withAppAttribute(ATTRIBUTE_POINTER_TAGGING, "allowNativeHeapPointerTagging", TYPE_BOOLEAN, 0, inPlaceOf)

    /**
     * Gives the app element another attribute. It takes the place of one that only this element has, because adding one
     * would move everything behind it.
     */
    private fun withAppAttribute(id: Int, attributeName: String, type: Byte, value: Int, inPlaceOf: Int): ByteArray {
        val app = attributes(chunks.first { it.type == START_ELEMENT && tag(it) == "application" })
        val attribute = requireNotNull(app.firstOrNull { attributeId(it) == inPlaceOf })
        val name = data.getInt(attribute + 4)
        val patched = bytes.copyOf()
        ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN).run {
            putInt(chunks.first { it.type == RESOURCE_MAP }.offset + 8 + 4 * name, id)
            putInt(attribute + 8, -1) // no raw text
            put(attribute + 15, type)
            putInt(attribute + 16, value)
        }
        // Android expects the attributes of an element in the order of their resource IDs.
        val sorted = app.sortedBy { if (it == attribute) id else attributeId(it) ?: Int.MAX_VALUE }
            .map { patched.copyOfRange(it, it + ATTRIBUTE_SIZE) }
        app.zip(sorted).forEach { (offset, record) -> record.copyInto(patched, offset) }
        return withStrings(patched, strings.mapIndexed { index, string -> if (index == name) attributeName else string })
    }

    /** A copy of a manifest with `<queries><package android:name="[name]" /></queries>`: Android lets the app see that one. */
    fun withVisiblePackage(name: String): ByteArray {
        val xml = BinaryXml(withStrings(bytes, strings + listOf("queries", "package", name)))
        val (queries, tag, text) = List(3) { strings.size + it }
        val attribute = xml.elements().flatten().first { xml.attributeId(it) == ATTRIBUTE_NAME }
        val out = ByteBuffer.allocate(2 * START_SIZE + ATTRIBUTE_SIZE + 2 * END_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        fun element(type: Int, size: Int, tag: Int) {
            out.putShort(type.toShort()).putShort(16).putInt(size)
            out.putInt(0).putInt(-1).putInt(-1).putInt(tag) // the line, no comment, no namespace, the name
        }
        fun start(tag: Int, attributes: Int) {
            element(START_ELEMENT, START_SIZE + attributes * ATTRIBUTE_SIZE, tag)
            out.putShort(20).putShort(ATTRIBUTE_SIZE.toShort()).putShort(attributes.toShort()).putShort(0).putInt(0)
        }
        start(queries, 0)
        start(tag, 1)
        val copy = out.position()
        out.put(xml.bytes, attribute, ATTRIBUTE_SIZE).putInt(copy + 8, text).put(copy + 15, TYPE_STRING).putInt(copy + 16, text)
        element(END_ELEMENT, END_SIZE, tag)
        element(END_ELEMENT, END_SIZE, queries)
        val app = xml.chunks.first { it.type == START_ELEMENT && xml.tag(it) == "application" }.offset
        val result = xml.bytes.copyOfRange(0, app) + out.array() + xml.bytes.copyOfRange(app, xml.bytes.size)
        return result.also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(4, it.size) }
    }

    fun packageName(): String = strings[data.getInt(packageAttribute() + 8)]

    /** A copy for the package [name]. Classes keep their names, and so do the components, which are classes. */
    fun withPackage(name: String): ByteArray {
        val old = packageName()
        return withStrings(bytes, strings.map { if (it.removePrefix(old) in NAMES_WITH_PACKAGE) name + it.removePrefix(old) else it })
    }

    /** A copy in which the texts that are a key of [names] have its value. */
    fun withNames(names: Map<String, String>): ByteArray = withStrings(bytes, strings.map { names[it] ?: it })

    /** Replaces the string pool of [source], a copy of [bytes]. */
    private fun withStrings(source: ByteArray, strings: List<String>): ByteArray {
        val pool = pool()
        val isPlain = data.getInt(pool.offset + 12) == 0 && data.getInt(pool.offset + 16) == 0
        require(isPlain) { "Only unsorted UTF-16 strings without styles are supported" }

        // Each string: its length, the characters, a zero.
        val start = POOL_HEADER + 4 * strings.size
        val size = (start + strings.sumOf { 2 * it.length + 4 } + 3) / 4 * 4
        val out = ByteBuffer.allocate(bytes.size - pool.size + size).order(ByteOrder.LITTLE_ENDIAN)
        out.put(source, 0, pool.offset + POOL_HEADER)
        out.putInt(4, out.capacity())
        out.putInt(pool.offset + 4, size)
        out.putInt(pool.offset + 8, strings.size)
        out.putInt(pool.offset + 20, start)
        var offset = 0
        for (string in strings) {
            out.putInt(offset)
            offset += 2 * string.length + 4
        }
        for (string in strings) out.putShort(string.length.toShort()).put(string.toByteArray(Charsets.UTF_16LE)).putShort(0)
        out.position(pool.offset + size)
        return out.put(source, pool.offset + pool.size, bytes.size - pool.offset - pool.size).array()
    }

    private fun pool() = chunks.first { it.type == STRING_POOL }

    /** `package` is the only attribute of a manifest element without a resource ID. */
    private fun packageAttribute() = chunks.first { it.type == START_ELEMENT }.let(::attributes)
        .first { strings[data.getInt(it + 4)] == "package" }

    private fun tag(element: Chunk) = string(data.getInt(element.offset + 20))

    /** The `android:name` of an element. */
    private fun name(attributes: List<Int>): String? =
        attributes.firstOrNull { attributeId(it) == ATTRIBUTE_NAME }?.let { string(data.getInt(it + 16)) }

    private fun findAttribute(id: Int): Int? = elements().flatten().firstOrNull { attributeId(it) == id && bytes[it + 15] != TYPE_NULL }

    /** The attributes of every start element. */
    private fun elements() = chunks.filter { it.type == START_ELEMENT }.map(::attributes)

    /** Offsets of the attributes of a start element. */
    private fun attributes(chunk: Chunk): List<Int> {
        val extension = chunk.offset + 16
        val first = extension + data.getShort(extension + 8)
        val size = data.getShort(extension + 10)
        return List(data.getShort(extension + 12).toInt()) { first + it * size }
    }

    private fun attributeId(attribute: Int): Int? = attributeIds.getOrNull(data.getInt(attribute + 4))

    private fun string(index: Int): String {
        val pool = pool().offset
        if (index !in 0 until data.getInt(pool + 8)) return ""
        val isUtf8 = data.getInt(pool + 16) and 0x100 != 0
        var offset = pool + data.getInt(pool + 20) + data.getInt(pool + 28 + 4 * index)
        return if (isUtf8) {
            // Length in characters, then in bytes; each takes one byte, or two when the top bit is set.
            offset += if (bytes[offset] < 0) 2 else 1
            val length = if (bytes[offset] < 0) (bytes[offset].toInt() and 0x7f shl 8) or (bytes[offset + 1].toInt() and 0xff) else bytes[offset].toInt()
            offset += if (bytes[offset] < 0) 2 else 1
            String(bytes, offset, length, Charsets.UTF_8)
        } else {
            // Manifest strings are far shorter than the 32767 characters that would need the long form.
            String(bytes, offset + 2, data.getShort(offset) * 2, Charsets.UTF_16LE)
        }
    }

    companion object {
        private const val FILE_HEADER = 8
        private const val STRING_POOL = 0x0001
        private const val XML_FILE = 0x0003
        private const val START_ELEMENT = 0x0102
        private const val END_ELEMENT = 0x0103
        private const val RESOURCE_MAP = 0x0180
        private const val POOL_HEADER = 28
        private val NAMES_WITH_PACKAGE = setOf("", ".androidx-startup", ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        private const val ATTRIBUTE_LABEL = 0x01010001
        private const val ATTRIBUTE_ICON = 0x01010002
        private const val ATTRIBUTE_NAME = 0x01010003
        private const val ATTRIBUTE_POINTER_TAGGING = 0x01010612
        private const val ATTRIBUTE_SIZE = 20
        private const val START_SIZE = 36 // without attributes
        private const val END_SIZE = 24
        private const val TYPE_NULL: Byte = 0x00
        private const val TYPE_REFERENCE: Byte = 0x01
        private const val TYPE_STRING: Byte = 0x03
        private const val TYPE_INT: Byte = 0x10
        private const val TYPE_BOOLEAN: Byte = 0x12

        fun isBinaryXml(bytes: ByteArray) = bytes.size > FILE_HEADER && bytes[0].toInt() == XML_FILE && bytes[1].toInt() == 0
    }
}
