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
import com.android.apksig.KeyConfig
import com.android.apksig.apk.ApkFormatException
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.Deflater

class ConversionException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_ORIGINAL, NOT_ARM64, UNSUPPORTED_VERSION }
}

/**
 * Turns an original Xiaomi Super Wallpaper APK, or the known port of Meizu's wallpapers, into one that runs on other
 * phones. It also accepts what an earlier version of itself made with the same key, and brings that up to date.
 *
 * @param shimDex the compiled `shim` classes
 * @param shimLibrary its native part, which Xiaomi's engines get instead of Android's libEGL.so
 * @param key signs the result, together with [certificate]
 * @param trustedCertificate SHA-256 of the certificate an original must be signed with
 * @param trustedFile SHA-256 of the one other file that is accepted
 */
class WallpaperConverter(
    private val shimDex: ByteArray,
    private val shimLibrary: ByteArray,
    private val key: PrivateKey,
    private val certificate: X509Certificate,
    private val trustedCertificate: String = XIAOMI_CERTIFICATE,
    private val trustedFile: String = FLYME_FILE,
) {
    private enum class Origin { XIAOMI, FLYME, CONVERTED }

    /**
     * Writes the converted [source] to [output].
     *
     * @param workDir needs room for one more copy of the APK
     * @param label the name Android shows for the wallpaper; Xiaomi's own ones are partly wrong or Chinese
     * @param packageName the package of the result, so that it can be installed next to the original
     * @param services for a package with several wallpapers: those that stay, as class to name
     * @param ambient whether Android may show it on the Always On Display. Only a system app may ask for that; Android
     *   refuses any other wallpaper that does.
     * @param aodService the wallpaper's class. It gets the name of Samsung's own wallpaper, because One UI 8.5 covers every
     *   other one with a dark layer on the Always On Display.
     * @param icon a square PNG for Meizu's wallpapers, which come without an icon
     */
    fun convert(
        source: File, output: File, workDir: File, label: String, packageName: String, services: Map<String, String> = emptyMap(),
        ambient: Boolean = false, icon: ByteArray? = null, aodService: String? = null,
    ) {
        val origin = verifyOrigin(source)
        val unsigned = File.createTempFile("unsigned", ".apk", workDir)
        try {
            patch(source, unsigned, origin, packageName, ambient, icon, aodService) { manifest ->
                val chosen = manifest.without { tag, name -> services.isNotEmpty() && tag == "service" && name !in services }
                val named = chosen.withLabel(label, services)
                val pictured = if (origin == Origin.FLYME && icon != null) BinaryXml(named).withIcon(FLYME_ICON, USES_CLEARTEXT_TRAFFIC) else named
                (if (aodService == null) pictured else pictured.withSamsungName(aodService)).forCurrentAndroid()
            }
            sign(unsigned, output)
        } catch (e: Exception) {
            output.delete()
            // BinaryXml refuses what it does not know, and code of another shape leads past its end.
            throw if (e is RuntimeException) ConversionException(ConversionException.Reason.UNSUPPORTED_VERSION, e) else e
        } finally {
            unsigned.delete()
        }
    }

    /** The shim's factory creates the class [service] when Android asks for Samsung's. All originals name this other factory. */
    private fun ByteArray.withSamsungName(service: String): ByteArray {
        val names = mapOf(service to AOD_SERVICE, "androidx.core.app.CoreComponentFactory" to "io.github.samsungsuperwallpapers.shim.WallpaperFactory")
        return BinaryXml(this).withNames(names).also { manifest ->
            require(BinaryXml(manifest).run { AOD_SERVICE in services() && strings.containsAll(names.values) }) { "Unknown service or factory" }
        }
    }

    /** Play Protect refuses to install an app that was made for an Android version more than two behind the phone's. */
    private fun ByteArray.forCurrentAndroid(): ByteArray {
        val manifest = BinaryXml(this)
        // From Android 11 on, native code gets marked pointers. The older engines keep the plain ones they were made with.
        val isOld = requireNotNull(manifest.intAttribute(TARGET_SDK_VERSION)) < 30
        val prepared = if (isOld) BinaryXml(manifest.withPlainPointers(ALLOW_BACKUP)) else manifest
        // Made for Android 11 or newer, it only sees the app that installed it, and no longer once that was installed again.
        return BinaryXml(prepared.withInt(TARGET_SDK_VERSION, TARGET_SDK)).withVisiblePackage(APP)
    }

    private fun verifyOrigin(source: File): Origin {
        val result = try {
            ApkVerifier.Builder(source).setMinCheckedPlatformVersion(MIN_SDK).build().verify()
        } catch (e: ApkFormatException) {
            throw ConversionException(ConversionException.Reason.NOT_ORIGINAL, e)
        } catch (e: IOException) {
            throw ConversionException(ConversionException.Reason.NOT_ORIGINAL, e)
        }
        val signer = result.signerCertificates.singleOrNull()?.let { sha256(it.encoded) }
        return when {
            !result.isVerified -> throw ConversionException(ConversionException.Reason.NOT_ORIGINAL)
            signer == sha256(certificate.encoded) -> Origin.CONVERTED
            signer == trustedCertificate -> Origin.XIAOMI
            sha256(source) == trustedFile -> Origin.FLYME
            else -> throw ConversionException(ConversionException.Reason.NOT_ORIGINAL)
        }
    }

    private fun patch(source: File, target: File, origin: Origin, packageName: String, ambient: Boolean, icon: ByteArray?, aodService: String?, withLabel: (BinaryXml) -> ByteArray) {
        val isConverted = origin == Origin.CONVERTED
        ZipFile.builder().setFile(source).get().use { zip ->
            val entries = zip.entries.toList()
            if (origin == Origin.XIAOMI && entries.none { it.name.startsWith("lib/arm64-v8a/") }) {
                throw ConversionException(ConversionException.Reason.NOT_ARM64)
            }
            fun read(entry: ZipArchiveEntry) = zip.getInputStream(entry).use { it.readBytes() }

            val patched = mutableMapOf<String, ByteArray>()
            val dexCount = entries.count { DEX.matches(it.name) }
            val shim = "classes${if (isConverted) dexCount else dexCount + 1}.dex"
            var redirected = 0
            var ambientModes = 0
            var oldPackage = ""
            var libraryMethod = ZipArchiveEntry.DEFLATED
            for (entry in entries) when {
                entry.name == "AndroidManifest.xml" -> {
                    // No wallpaper opens a screen, but Unity's own one lets every app run code in Saturn and Mars (CVE-2025-59489).
                    val harmless = BinaryXml(read(entry)).without { tag, name ->
                        tag.startsWith("activity") || tag == "queries" || tag.startsWith("uses-permission") && !isHarmless(name.orEmpty())
                    }
                    oldPackage = harmless.packageName()
                    patched[entry.name] = withLabel(BinaryXml(harmless.withPackage(packageName)))
                }

                DEX.matches(entry.name) && entry.name != shim -> {
                    val dex = read(entry)
                    val renamed = if (isConverted) 0 else DexPatcher.redirectSettings(dex)
                    redirected += renamed
                    val draws = DexPatcher.redirectDrawing(dex)
                    if (renamed + Limits.unlockDex(dex) > 0 || draws) patched[entry.name] = dex
                }

                entry.name == UNITY_ENGINE -> {
                    val engine = read(entry)
                    if (Limits.unlockUnity(engine) > 0) patched[entry.name] = engine
                }

                LIBRARY.matches(entry.name) -> {
                    val library = read(entry)
                    // In all of them, because an engine also finds what the libraries around it need.
                    val draws = ElfPatcher.replaceNeeded(library, "libEGL.so", "libSSW.so")
                    // Geometry prefers Vulkan, where the shim could not change anything. Now it does not find it and
                    // takes OpenGL, as the other wallpapers made with Unity do.
                    val changes = entry.name.endsWith("libunity.so") && ElfPatcher.replaceText(library, "libvulkan.so", "no-vulkan.so")
                    if (draws || changes) patched[entry.name] = library
                    if (draws || entry.name == SHIM_LIBRARY) {
                        patched[SHIM_LIBRARY] = shimLibrary
                        libraryMethod = entry.method
                    }
                }

                entry.name.startsWith("res/") && entry.name.endsWith(".xml") -> {
                    val xml = read(entry).takeIf(BinaryXml::isBinaryXml)?.let(::BinaryXml)
                    if (xml?.intAttribute(SUPPORTS_AMBIENT_MODE) != null) {
                        ambientModes++
                        // The author would appear under the name of the wallpaper, as "... ported by ..." in Flyme's case.
                        patched[entry.name] = BinaryXml(xml.withBoolean(SUPPORTS_AMBIENT_MODE, ambient)).withoutAttribute(AUTHOR)
                    }
                }
            }
            // Without these two the wallpaper could not be applied, or would crash.
            if (!isConverted && redirected == 0 || origin == Origin.XIAOMI && ambientModes == 0) {
                throw ConversionException(ConversionException.Reason.UNSUPPORTED_VERSION)
            }
            patched[shim] = shimDex
            if (icon != null && zip.getEntry(FLYME_ICON_FILE) != null) patched[FLYME_ICON_FILE] = icon
            if (aodService != null) patched[SERVICE_FILE] = aodService.toByteArray()
            patched[VERSION_FILE] = version(ambient).toByteArray()
            zip.getEntry(RESOURCES)?.let { patched[RESOURCES] = read(it).also { ResourceTable.renamePackage(it, oldPackage, packageName) } }

            ZipArchiveOutputStream(target).use { out ->
                out.setLevel(Deflater.BEST_SPEED) // Unity's wallpapers take 40 % less time and one more megabyte
                zip.copyRawEntries(out) { it.name !in patched && !UNUSED.matches(it.name) && !OLD_SIGNATURE.matches(it.name) }
                for ((name, bytes) in patched) {
                    out.putArchiveEntry(ZipArchiveEntry(name).apply {
                        // Android 11 refuses a compressed resource table, and native code must be as the manifest says.
                        if (name == RESOURCES || (if (name == SHIM_LIBRARY) libraryMethod else zip.getEntry(name)?.method) == ZipArchiveEntry.STORED) {
                            method = ZipArchiveEntry.STORED
                            size = bytes.size.toLong()
                            crc = CRC32().apply { update(bytes) }.value
                        }
                    })
                    out.write(bytes)
                    out.closeArchiveEntry()
                }
            }
        }
    }

    private fun sign(unsigned: File, output: File) {
        val signer = ApkSigner.SignerConfig.Builder("wallpaper", KeyConfig.Jca(key), listOf(certificate)).build()
        ApkSigner.Builder(listOf(signer))
            .setInputApk(unsigned)
            .setOutputApk(output)
            .setMinSdkVersion(MIN_SDK)
            .setV1SigningEnabled(false)
            .setLibraryPageAlignmentBytes(16 * 1024)
            .build()
            .sign()
    }

    private fun isHarmless(permission: String) =
        permission in HARMLESS_PERMISSIONS || permission.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")

    companion object {
        /** The class name by which One UI 8.5 recognises Samsung's own wallpaper for the Always On Display. */
        const val AOD_SERVICE = "com.samsung.android.wonderland.wallpaper.service.WonderLandWallpaperReloadedService"

        /** Xiaomi's "MIUI" certificate, which signs all six Super Wallpapers. */
        const val XIAOMI_CERTIFICATE = "c9009d01ebf9f5d0302bc71b2fe9aa9a47a432bba17308a3111b75d7b2149025"

        /** The certificate of Ouxyl's ports, such as Flyme Alive Wallpapers. Says who made an app, not that it is safe. */
        private const val PORT_CERTIFICATE = "4f1ddf3c18f970903983f20126180032bd1021f643a773d8708685631733610c"

        /** Flyme Alive Wallpapers 1.3.3_nonroot from APKMirror. Only this file was examined, so only this file is trusted. */
        const val FLYME_FILE = "d54b54e3a93d73363bfa4d043fa89799c0fcedd2c507bff611bd698c4738ea36"

        /** The preview of a video in it that is left out. Its place takes the icon. */
        private const val FLYME_ICON = 0x7f0700c0
        private const val FLYME_ICON_FILE = "res/drawable-nodpi/mz_video_wallpaper_thumb_m2461_v1.png"
        private const val USES_CLEARTEXT_TRAFFIC = 0x010104ec

        /** Files in it that nothing opens, one of them with unknown content, and the videos of wallpapers without an AOD scene. */
        private val UNUSED = Regex("assets/(heinlh\\.dat|supplierconfig\\.json|video/mz_video_wallpaper_.*)")

        private const val UNITY_ENGINE = "lib/arm64-v8a/libil2cpp.so"

        private val LIBRARY = Regex("lib/arm64-v8a/.+\\.so")
        private const val SHIM_LIBRARY = "lib/arm64-v8a/libSSW.so"

        /** Android 11. Older versions lack WindowManager.getMaximumWindowMetrics(), which the wallpapers call. */
        private const val MIN_SDK = 30

        /** The app, whose settings the wallpapers read. */
        private const val APP = "io.github.huseyinymk.superwallpapers"

        /** Android 16, as the app itself. Play Protect accepts it up to Android 18. */
        private const val TARGET_SDK = 36
        private const val TARGET_SDK_VERSION = 0x01010270
        private const val ALLOW_BACKUP = 0x01010280 // all wallpapers have it, and the older ones only say what is the default

        /** Raise this when converted wallpapers should be converted again after an update of the app. */
        private const val VERSION = "24"
        private const val VERSION_FILE = "assets/converter-version"
        /** Where the shim finds the name of the maker's class. */
        private const val SERVICE_FILE = "assets/wallpaper-service"
        private const val RESOURCES = "resources.arsc"

        private fun version(ambient: Boolean) = if (ambient) "$VERSION ambient" else VERSION

        /** Whether the converted wallpaper [apk] was made by this version of the converter, with this [ambient] setting. */
        fun isUpToDate(apk: File, ambient: Boolean = false): Boolean = java.util.zip.ZipFile(apk).use { zip ->
            zip.getEntry(VERSION_FILE)?.let { entry -> zip.getInputStream(entry).use { String(it.readBytes()) } } == version(ambient)
        }

        fun isXiaomi(certificate: ByteArray) = sha256(certificate) == XIAOMI_CERTIFICATE
        fun isPort(certificate: ByteArray) = sha256(certificate) == PORT_CERTIFICATE

        private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
            }
            return digest.digest().toHex()
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

        private const val SUPPORTS_AMBIENT_MODE = 0x0101058d
        private const val AUTHOR = 0x010102b4

        /** The last one is only ever given to system apps, see `ambient` in [convert]. */
        private val HARMLESS_PERMISSIONS = setOf(
            "android.permission.SET_WALLPAPER", "android.permission.VIBRATE", "android.permission.AMBIENT_WALLPAPER",
        )
        private val DEX = Regex("classes\\d*\\.dex")
        private val OLD_SIGNATURE = Regex("META-INF/(MANIFEST\\.MF|[^/]+\\.(SF|RSA|DSA|EC))")
    }
}
