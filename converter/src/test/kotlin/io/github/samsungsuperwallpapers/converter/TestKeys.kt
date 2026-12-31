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
import com.android.apksig.KeyConfig
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate

/** Throw-away signing keys, created with the JDK's keytool for each test run. */
internal class TestKeys(val key: PrivateKey, val certificate: X509Certificate) {
    val sha256 = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }

    fun toSignerConfig(): ApkSigner.SignerConfig =
        ApkSigner.SignerConfig.Builder("test", KeyConfig.Jca(key), listOf(certificate)).build()

    companion object {
        val xiaomi by lazy { create("xiaomi") }
        val phone by lazy { create("phone") }

        private fun create(name: String): TestKeys {
            val store = Files.createTempDirectory("keys").resolve("$name.p12").toFile()
            val keytool = File(System.getProperty("java.home"), "bin/keytool").path
            val exit = ProcessBuilder(
                keytool, "-genkeypair", "-keystore", store.path, "-storetype", "PKCS12", "-alias", name,
                "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "2", "-storepass", "password", "-dname", "CN=$name",
            ).inheritIO().start().waitFor()
            check(exit == 0) { "keytool failed" }
            val keys = KeyStore.getInstance("PKCS12").apply { store.inputStream().use { load(it, "password".toCharArray()) } }
            store.parentFile.deleteRecursively()
            return TestKeys(keys.getKey(name, "password".toCharArray()) as PrivateKey, keys.getCertificate(name) as X509Certificate)
        }
    }
}
