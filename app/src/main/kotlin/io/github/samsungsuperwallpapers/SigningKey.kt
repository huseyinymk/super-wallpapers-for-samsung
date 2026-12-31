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

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/** The key that signs converted wallpapers. It is created on this phone and cannot leave the Android Keystore. */
object SigningKey {
    private const val ALIAS = "wallpaper-signer"
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** The certificate of the key, or null when no wallpaper has been converted yet or the keystore does not answer. */
    val existingCertificate get() = try {
        store.getCertificate(ALIAS) as X509Certificate?
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: ProviderException) {
        null
    }

    fun getOrCreate(): Pair<PrivateKey, X509Certificate> {
        val store = store
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, store.provider).run {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .build(),
                )
                generateKeyPair()
            }
        }
        return store.getKey(ALIAS, null) as PrivateKey to existingCertificate!!
    }
}
