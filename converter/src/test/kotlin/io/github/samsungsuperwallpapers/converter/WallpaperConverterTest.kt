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

import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class WallpaperConverterTest {
    @get:Rule val tmp = TemporaryFolder()

    private val shim = "shim dex bytes".toByteArray()
    private val library = "native code".toByteArray()
    private lateinit var fixture: File
    private lateinit var output: File

    @Before fun setUp() {
        fixture = signedFixture()
        output = File(tmp.root, "converted.apk")
    }

    /** The fixture is stored unsigned; "Xiaomi" signs it here. [edit] changes an entry, or drops it by returning null. */
    private fun signedFixture(edit: (String, ByteArray) -> ByteArray? = { _, bytes -> bytes }): File {
        val unsigned = tmp.newFile()
        ZipOutputStream(unsigned.outputStream()).use { out ->
            ZipInputStream(javaClass.getResourceAsStream("/fixture.apk")!!).use { input ->
                for (entry in generateSequence(input::getNextEntry)) {
                    val bytes = edit(entry.name, input.readBytes()) ?: continue
                    out.putNextEntry(ZipEntry(entry.name).apply {
                        if (entry.name.endsWith(".so") || entry.name.endsWith(".arsc")) {
                            method = ZipEntry.STORED
                            size = bytes.size.toLong()
                            crc = CRC32().apply { update(bytes) }.value
                        }
                    })
                    out.write(bytes)
                }
            }
        }
        return File(tmp.root, "fixture.apk").also {
            ApkSigner.Builder(listOf(TestKeys.xiaomi.toSignerConfig()))
                .setInputApk(unsigned).setOutputApk(it).build().sign()
            unsigned.delete()
        }
    }

    private fun reasonFor(apk: File) = assertThrows(ConversionException::class.java) {
        converter().convert(apk, output, tmp.root, LABEL, PACKAGE)
    }.reason

    private fun converter(trusted: String = TestKeys.xiaomi.sha256, trustedFile: String = "") =
        WallpaperConverter(shim, library, TestKeys.phone.key, TestKeys.phone.certificate, trusted, trustedFile)

    /** Like Meizu's wallpapers: signed by a stranger, without native code and ambient mode. */
    private fun port(manifest: (ByteArray) -> ByteArray = { it }) = signedFixture { name, bytes ->
        when {
            name.startsWith("lib/") || name == "res/xml/wallpaper.xml" -> null
            name == "AndroidManifest.xml" -> manifest(bytes)
            else -> bytes
        }
    }

    private fun sha256(file: File) =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private fun convertFixture() = ZipFile(output.also { converter().convert(fixture, it, tmp.root, LABEL, PACKAGE) })

    private fun ZipFile.bytes(name: String) = getInputStream(getEntry(name)).use { it.readBytes() }

    @Test fun `output is signed with the phone's key only`() {
        convertFixture().close()
        val result = ApkVerifier.Builder(output).setMinCheckedPlatformVersion(30).build().verify()
        assertTrue(result.allErrors.toString(), result.isVerified)
        assertEquals(listOf(TestKeys.phone.certificate), result.signerCertificates)
    }

    @Test fun `ambient mode is switched off`() = convertFixture().use {
        assertEquals(0, BinaryXml(it.bytes("res/xml/wallpaper.xml")).intAttribute(AMBIENT_MODE))
    }

    @Test fun `ambient mode can be switched on, off and on again`() {
        var source = fixture
        for (ambient in listOf(true, false, true)) {
            val result = File(tmp.root, "ambient-$ambient-${source.name}")
            converter().convert(source, result, tmp.root, LABEL, PACKAGE, ambient = ambient)
            ZipFile(result).use {
                assertEquals(if (ambient) -1 else 0, BinaryXml(it.bytes("res/xml/wallpaper.xml")).intAttribute(AMBIENT_MODE))
            }
            assertTrue(WallpaperConverter.isUpToDate(result, ambient))
            assertFalse(WallpaperConverter.isUpToDate(result, !ambient))
            source = result
        }
    }

    @Test fun `an app without an icon can get one`() {
        val manifest = BinaryXml(ZipFile(fixture).use { it.bytes("AndroidManifest.xml") })
        val result = BinaryXml(manifest.withIcon(0x7f0700c0, inPlaceOf = EXTRACT_NATIVE_LIBS))
        assertEquals(0x7f0700c0, result.intAttribute(ICON))
        assertNull(result.intAttribute(EXTRACT_NATIVE_LIBS))
        assertEquals(manifest.labels(), result.labels())
        assertTrue("icon" in result.strings)
    }

    @Test fun `an attribute can be removed`() {
        val xml = BinaryXml(ZipFile(fixture).use { it.bytes("res/xml/wallpaper.xml") })
        assertNull(BinaryXml(xml.withoutAttribute(AMBIENT_MODE)).intAttribute(AMBIENT_MODE))
        assertArrayEquals(xml.bytes, xml.withoutAttribute(0x01010000)) // it has none
    }

    /** Play Protect refused Earth on Android 16, because it said it was made for Android 9. */
    @Test fun `the wallpaper is made for a current Android`() = convertFixture().use {
        assertEquals(28, BinaryXml(ZipFile(fixture).use { old -> old.bytes("AndroidManifest.xml") }).intAttribute(TARGET_SDK))
        val manifest = BinaryXml(it.bytes("AndroidManifest.xml"))
        assertEquals(36, manifest.intAttribute(TARGET_SDK))
        assertEquals("native code gets the same pointers as before", 0, manifest.intAttribute(POINTER_TAGGING))
        assertTrue("allowNativeHeapPointerTagging" in manifest.strings)
    }

    /** After the app was removed and installed again, the wallpapers no longer found it, and their settings did nothing. */
    @Test fun `the wallpaper may see the app with its settings`() {
        var source = fixture
        for (round in 1..2) {
            val result = File(tmp.root, "seeing-$round.apk")
            converter().convert(source, result, tmp.root, LABEL, PACKAGE)
            val manifest = BinaryXml(ZipFile(result).use { it.bytes("AndroidManifest.xml") })
            assertEquals("round $round", listOf("io.github.huseyinymk.superwallpapers"), manifest.visiblePackages())
            assertEquals(listOf("example.Wallpaper"), manifest.services())
            assertEquals(36, manifest.intAttribute(TARGET_SDK))
            source = result
        }
    }

    @Test fun `every label becomes the given name`() = convertFixture().use {
        val manifest = BinaryXml(it.bytes("AndroidManifest.xml"))
        assertEquals(listOf(LABEL, LABEL), manifest.labels()) // application and service
        assertTrue("android.permission.SET_WALLPAPER" in manifest.permissions()) // the other strings are intact
    }

    @Test fun `the result is recognised as up to date, other packages are not`() {
        convertFixture().close()
        assertTrue(WallpaperConverter.isUpToDate(output))
        assertFalse(WallpaperConverter.isUpToDate(fixture))
    }

    @Test fun `a converted wallpaper can be converted again`() {
        convertFixture().close()
        val newShim = "a newer shim".toByteArray()
        val updated = File(tmp.root, "updated.apk")
        WallpaperConverter(newShim, library, TestKeys.phone.key, TestKeys.phone.certificate, TestKeys.xiaomi.sha256)
            .convert(output, updated, tmp.root, "New name", PACKAGE)

        ZipFile(updated).use { zip ->
            assertArrayEquals(newShim, zip.bytes("classes2.dex"))
            assertNull(zip.getEntry("classes3.dex"))
            val manifest = BinaryXml(zip.bytes("AndroidManifest.xml"))
            assertEquals(listOf("New name", "New name"), manifest.labels())
            assertEquals(36, manifest.intAttribute(TARGET_SDK))
            assertEquals(0, manifest.intAttribute(POINTER_TAGGING))
        }
        assertTrue(ApkVerifier.Builder(updated).setMinCheckedPlatformVersion(30).build().verify().isVerified)
    }

    @Test fun `the package is renamed, its classes are not`() = convertFixture().use {
        val manifest = BinaryXml(it.bytes("AndroidManifest.xml"))
        assertEquals(PACKAGE, manifest.packageName())
        val names = manifest.strings.filter { name -> "fixture" in name.lowercase() || name.startsWith(PACKAGE) }.toSet()
        assertEquals(
            setOf(PACKAGE, "$PACKAGE.androidx-startup", "$PACKAGE.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", "example.fixture.Startup", "Fixture"),
            names,
        )
    }

    /** Code looks resources up by the name of its package. Android 11 wants the table uncompressed and aligned. */
    @Test fun `the resource table has the new package too`() {
        convertFixture().close()
        org.apache.commons.compress.archivers.zip.ZipFile.builder().setFile(output).get().use { zip ->
            val table = zip.getEntry("resources.arsc")
            assertEquals(ZipEntry.STORED, table.method)
            assertEquals(0L, table.dataOffset % 4)
            val text = String(zip.getInputStream(table).readBytes(), Charsets.UTF_16LE)
            assertTrue("$PACKAGE\u0000" in text)
            assertFalse("example.fixture\u0000" in text)
        }
    }

    @Test fun `only harmless permissions stay`() = convertFixture().use {
        assertEquals(
            listOf(
                "android.permission.SET_WALLPAPER",
                "$PACKAGE.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            ),
            BinaryXml(it.bytes("AndroidManifest.xml")).permissions(),
        )
    }

    /** Any app could open the one of Saturn and Mars and have it load foreign code: CVE-2025-59489 in Unity. */
    @Test fun `a wallpaper has no screens`() = convertFixture().use {
        assertEquals(listOf("example.Player"), BinaryXml(ZipFile(fixture).use { apk -> apk.bytes("AndroidManifest.xml") }).activities())
        assertEquals(emptyList<String>(), BinaryXml(it.bytes("AndroidManifest.xml")).activities())
    }

    @Test fun `settings calls are redirected and the dex checksums are valid`() = convertFixture().use {
        val dex = it.bytes("classes.dex")
        val text = String(dex, Charsets.ISO_8859_1)
        for (name in listOf("Securf", "Systen", "Globam")) assertTrue(name, "Landroid/provider/Settings\$$name;" in text)
        for (name in listOf("Secure", "System", "Global")) assertFalse(name, "Landroid/provider/Settings\$$name;" in text)

        val sha1 = MessageDigest.getInstance("SHA-1").apply { update(dex, 32, dex.size - 32) }.digest()
        assertArrayEquals(sha1, dex.copyOfRange(12, 32))
        val adler = Adler32().apply { update(dex, 12, dex.size - 12) }.value.toInt()
        assertEquals(adler, ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN).getInt(8))
    }

    @Test fun `the shim becomes the last dex`() = convertFixture().use {
        assertArrayEquals(shim, it.bytes("classes2.dex"))
    }

    @Test fun `everything else is copied and native libraries stay uncompressed`() = convertFixture().use { converted ->
        ZipFile(fixture).use { original ->
            assertArrayEquals(original.bytes(LIBRARY), converted.bytes(LIBRARY))
        }
        assertEquals(ZipEntry.STORED, converted.getEntry(LIBRARY).method)
    }

    @Test fun `an APK that Xiaomi did not sign is refused`() {
        val error = assertThrows(ConversionException::class.java) {
            converter(trusted = "00".repeat(32)).convert(fixture, output, tmp.root, LABEL, PACKAGE)
        }
        assertEquals(ConversionException.Reason.NOT_ORIGINAL, error.reason)
        assertFalse(output.exists())
    }

    @Test fun `a modified APK is refused`() {
        fixture.writeBytes(fixture.readBytes().also { it[it.size / 3] = (it[it.size / 3] + 1).toByte() })
        assertEquals(ConversionException.Reason.NOT_ORIGINAL, reasonFor(fixture))
    }

    @Test fun `a file that is no APK is refused`() {
        fixture.writeText("hello")
        assertEquals(ConversionException.Reason.NOT_ORIGINAL, reasonFor(fixture))
    }

    @Test fun `an APK without 64-bit code is refused`() {
        val apk = signedFixture { name, bytes -> bytes.takeUnless { name.startsWith("lib/") } }
        assertEquals(ConversionException.Reason.NOT_ARM64, reasonFor(apk))
    }

    @Test fun `an APK without an ambient wallpaper is refused`() {
        val apk = signedFixture { name, bytes -> bytes.takeUnless { name == "res/xml/wallpaper.xml" } }
        assertEquals(ConversionException.Reason.UNSUPPORTED_VERSION, reasonFor(apk))
    }

    @Test fun `an APK with an unknown manifest format is refused`() {
        val apk = signedFixture { name, bytes ->
            // Byte 24 holds the flags of the string pool; 1 means "sorted".
            if (name == "AndroidManifest.xml") bytes.also { it[24] = 1 } else bytes
        }
        assertEquals(ConversionException.Reason.UNSUPPORTED_VERSION, reasonFor(apk))
    }

    /** It once closed the app instead of showing a message. */
    @Test fun `an APK with code of an unknown shape is refused`() {
        val library = ByteBuffer.allocate(70).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0, 0x464c457f).putLong(0x20, 1_000).putShort(0x38, 1).array() // its list of segments is outside of the file
        for ((code, broken) in listOf("classes.dex" to ByteArray(70), "lib/arm64-v8a/libfixture.so" to library)) {
            val apk = signedFixture { name, bytes -> if (name == code) broken else bytes }
            assertEquals(code, ConversionException.Reason.UNSUPPORTED_VERSION, reasonFor(apk))
            assertFalse(output.exists())
        }
    }

    @Test fun `an APK that already uses a shim name is refused`() {
        val apk = signedFixture { name, bytes ->
            if (name != "classes.dex") bytes
            else String(bytes, Charsets.ISO_8859_1).replace("Settings\$System;", "Settings\$Securf;").toByteArray(Charsets.ISO_8859_1)
        }
        assertEquals(ConversionException.Reason.UNSUPPORTED_VERSION, reasonFor(apk))
        assertFalse(output.exists())
    }

    @Test fun `the known port converts, and converts again`() {
        val port = port()
        val converter = converter(trusted = "", trustedFile = sha256(port))
        converter.convert(port, output, tmp.root, LABEL, PACKAGE)
        val updated = File(tmp.root, "updated.apk")
        converter.convert(output, updated, tmp.root, LABEL, PACKAGE)
        assertTrue(ApkVerifier.Builder(updated).setMinCheckedPlatformVersion(30).build().verify().isVerified)
    }

    @Test fun `another file with the signature of the port is refused`() {
        val known = sha256(port())
        val other = port { it + ByteArray(4) }
        val error = assertThrows(ConversionException::class.java) {
            converter(trusted = "", trustedFile = known).convert(other, output, tmp.root, LABEL, PACKAGE)
        }
        assertEquals(ConversionException.Reason.NOT_ORIGINAL, error.reason)
    }

    @Test fun `a service can have its own name`() {
        val manifest = BinaryXml(ZipFile(fixture).use { it.bytes("AndroidManifest.xml") })
        assertEquals(listOf(LABEL, "Stardust"), BinaryXml(manifest.withLabel(LABEL, mapOf("example.Wallpaper" to "Stardust"))).labels())
    }

    @Test fun `services without a name are left out, the rest stays`() {
        val manifest = BinaryXml(ZipFile(fixture).use { it.bytes("AndroidManifest.xml") })
        assertEquals(1, manifest.without { tag, name -> tag == "service" && name != "example.Wallpaper" }.services().size)
        val without = manifest.without { tag, _ -> tag == "service" }
        assertEquals(emptyList<String>(), without.services())
        assertEquals(listOf("Fixture"), without.labels())
        assertEquals(manifest.permissions(), without.permissions())
    }

    /** One UI puts a dark layer over every wallpaper on the Always On Display, except over Samsung's own. */
    @Test fun `a wallpaper gets the name of Samsung's own one, also when it is converted again`() {
        var source = fixture
        for (round in 1..2) {
            val result = File(tmp.root, "named-$round.apk")
            converter().convert(source, result, tmp.root, LABEL, PACKAGE, aodService = "example.Wallpaper")
            ZipFile(result).use {
                val manifest = BinaryXml(it.bytes("AndroidManifest.xml"))
                assertTrue(WallpaperConverter.AOD_SERVICE in manifest.services())
                assertFalse("example.Wallpaper" in manifest.strings)
                assertTrue("io.github.samsungsuperwallpapers.shim.WallpaperFactory" in manifest.strings)
                assertEquals("example.Wallpaper", String(it.bytes("assets/wallpaper-service")))
            }
            source = result
        }
    }

    @Test fun `a version without this service is refused`() {
        val error = assertThrows(ConversionException::class.java) {
            converter().convert(fixture, output, tmp.root, LABEL, PACKAGE, aodService = "example.Other")
        }
        assertEquals(ConversionException.Reason.UNSUPPORTED_VERSION, error.reason)
    }

    @Test fun `temporary files are removed`() {
        val before = tmp.root.list()!!.toSet()
        convertFixture().close()
        assertEquals(before + "converted.apk", tmp.root.list()!!.toSet())
    }

    @Test fun `all real wallpapers convert`() {
        val apks = File(System.getProperty("realApks")).listFiles { f -> f.extension == "apk" }.orEmpty()
        assumeTrue("no original APKs on this machine", apks.isNotEmpty())
        val icon = "a picture".toByteArray()
        for (apk in apks) {
            WallpaperConverter(shim, library, TestKeys.phone.key, TestKeys.phone.certificate)
                .convert(apk, output, tmp.root, LABEL, PACKAGE, icon = icon, aodService = superWallpaper(apk))
            assertTrue(apk.name, ApkVerifier.Builder(output).setMinCheckedPlatformVersion(30).build().verify().isVerified)
            ZipFile(output).use { zip ->
                if ("flyme" in apk.name) {
                    val updated = File(tmp.root, "updated.apk")
                    WallpaperConverter(shim, library, TestKeys.phone.key, TestKeys.phone.certificate)
                        .convert(output, updated, tmp.root, LABEL, PACKAGE, icon = "a newer one".toByteArray())
                    ZipFile(updated).use { assertArrayEquals("a newer one".toByteArray(), it.bytes("res/drawable-nodpi/mz_video_wallpaper_thumb_m2461_v1.png")) }
                    assertArrayEquals(icon, zip.bytes("res/drawable-nodpi/mz_video_wallpaper_thumb_m2461_v1.png"))
                    assertEquals(0x7f0700c0, BinaryXml(zip.bytes("AndroidManifest.xml")).intAttribute(ICON))
                }
                val manifest = BinaryXml(zip.bytes("AndroidManifest.xml"))
                assertEquals(apk.name, "flyme" !in apk.name, "io.github.samsungsuperwallpapers.shim.WallpaperFactory" in manifest.strings)
                assertEquals(apk.name, emptyList<String>(), manifest.activities())
                assertEquals(apk.name, 36, manifest.intAttribute(TARGET_SDK))
                assertEquals(apk.name, listOf("io.github.huseyinymk.superwallpapers"), manifest.visiblePackages())
                val isOld = listOf("earth", "moon", "snowmountain").any { it in apk.name }
                assertEquals(apk.name, if (isOld) 0 else null, manifest.intAttribute(POINTER_TAGGING))
                val permissions = manifest.permissions()
                assertFalse("android.permission.INTERNET" in permissions)
                assertTrue("android.permission.AMBIENT_WALLPAPER" in permissions)
                assertNull(zip.getEntry("assets/heinlh.dat"))
                val libraries = zip.entries().toList().filter { it.name.endsWith(".so") }
                assertEquals(apk.name, "flyme" !in apk.name, libraries.any { it.name == "lib/arm64-v8a/libSSW.so" })
                for (entry in libraries) if (entry.name.endsWith("libSSW.so")) {
                    assertArrayEquals(library, zip.bytes(entry.name))
                    assertEquals("as the manifest says", libraries.first().method, entry.method)
                } else {
                    val code = zip.bytes(entry.name)
                    assertFalse("the shim is in between", ElfPatcher.replaceNeeded(code, "libEGL.so", "libSSW.so"))
                    assertFalse("Unity takes OpenGL", entry.name.endsWith("libunity.so") && "libvulkan.so" in String(code, Charsets.ISO_8859_1))
                }
                zip.getEntry("lib/arm64-v8a/libil2cpp.so")?.let { assertEquals("the engine is done", 0, Limits.unlockUnity(zip.bytes(it.name))) }
                for (dex in zip.entries().toList().filter { it.name.matches(Regex("classes\\d*\\.dex")) && it.size > 1000 }) {
                    assertEquals("the limits are gone", 0, Limits.unlockDex(zip.bytes(dex.name)))
                    assertFalse("the shim is in between", DexPatcher.redirectDrawing(zip.bytes(dex.name)))
                }
                for (entry in zip.entries().toList().filter { it.name.startsWith("res/") && it.name.endsWith(".xml") }) {
                    val xml = zip.bytes(entry.name).takeIf(BinaryXml::isBinaryXml)?.let(::BinaryXml) ?: continue
                    if (xml.intAttribute(AMBIENT_MODE) != null) assertNull(entry.name, xml.intAttribute(AUTHOR))
                }
            }
        }
    }

    private fun superWallpaper(apk: File): String? {
        val id = apk.nameWithoutExtension.substringAfterLast('.')
        return if ("flyme" in apk.name) null else "com.miui.miwallpaper.$id.superwallpaper.${id.replaceFirstChar(Char::uppercase)}SuperWallpaper"
    }

    private companion object {
        const val LIBRARY = "lib/arm64-v8a/libfixture.so"
        const val AMBIENT_MODE = 0x0101058d
        const val AUTHOR = 0x010102b4
        const val ICON = 0x01010002
        const val EXTRACT_NATIVE_LIBS = 0x010104ea
        const val TARGET_SDK = 0x01010270
        const val POINTER_TAGGING = 0x01010612
        const val LABEL = "Snow Mountain - Super Wallpaper"
        const val PACKAGE = "io.github.huseyinymk.superwallpapers.snowmountain" // longer than the original one
    }
}
