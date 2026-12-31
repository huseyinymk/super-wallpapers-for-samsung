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

import android.app.Application
import android.app.WallpaperInfo
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.Signature
import android.content.pm.SigningInfo
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import com.android.apksig.ApkSigner
import com.android.apksig.KeyConfig
import io.github.samsungsuperwallpapers.converter.WallpaperConverter
import io.github.samsungsuperwallpapers.xposed.AodModule
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Provider
import java.security.Security
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.model.FrameworkMethod
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.internal.bytecode.InstrumentationConfiguration
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowLooper

/** What happens to a converted wallpaper that has to be converted again. */
@RunWith(OwnZipLibrary::class)
@Config(shadows = [InstallerSession::class, UpdateWallpaperTest.Wallpapers::class, UpdateWallpaperTest.Info::class])
class UpdateWallpaperTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app = getApplicationContext<Application>()
    private val earth = SuperWallpaper.EARTH

    @Before fun setUp() {
        System.setProperty("https.proxyHost", "127.0.0.1") // no update check on the real GitHub
        System.setProperty("https.proxyPort", "9")
        ShadowBuild.setManufacturer("samsung")
        Security.addProvider(Keys())
        InstallerSession.answer = PackageInstaller.STATUS_SUCCESS
        InstallerSession.failure = null
        applied = null
    }

    @After fun tearDown() = Security.removeProvider(KEYSTORE)

    /** Installs the small wallpaper of the converter's tests as Earth, converted with this [ambient] setting. */
    private fun install(ambient: Boolean, isOld: Boolean = false) {
        val signed = tmp.newFile()
        ApkSigner.Builder(listOf(ApkSigner.SignerConfig.Builder("test", KeyConfig.Jca(keyOf("maker")), listOf(certificateOf("maker"))).build()))
            .setInputApk(File("../converter/src/test/resources/fixture.apk")).setOutputApk(signed).build().sign()
        val converted = tmp.newFile()
        val maker = MessageDigest.getInstance("SHA-256").digest(certificateOf("maker").encoded).joinToString("") { "%02x".format(it) }
        WallpaperConverter(ByteArray(1), ByteArray(1), keyOf("phone"), certificateOf("phone"), trustedCertificate = maker)
            .convert(signed, converted, tmp.root, earth.label, earth.packageName, ambient = ambient, aodService = "example.Wallpaper")
        if (isOld) ZipOutputStream(converted.outputStream()).use {
            it.putNextEntry(ZipEntry("assets/converter-version"))
            it.write("1".toByteArray())
        }
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = earth.packageName
            applicationInfo = ApplicationInfo().apply { sourceDir = converted.path }
            signingInfo = SigningInfo().also { shadowOf(it).setSignatures(arrayOf(Signature(certificateOf("phone").encoded))) }
        })
    }

    private fun switchModuleOn() = shadowOf(app.packageManager).installPackage(PackageInfo().apply {
        packageName = app.packageName
        requestedPermissions = arrayOf(AodModule.AMBIENT_WALLPAPER)
        requestedPermissionsFlags = intArrayOf(PackageInfo.REQUESTED_PERMISSION_GRANTED)
    })

    private fun waitUntil(isDone: () -> Boolean) {
        repeat(200) {
            ShadowLooper.idleMainLooper()
            if (isDone()) return
            Thread.sleep(50)
        }
        throw AssertionError("Still waiting")
    }

    /** What the app opens after the update. */
    private fun update(): Intent? {
        val model = MainViewModel(app)
        model.convertInstalled(earth)
        waitUntil { model.busy == null }
        assertNull(model.message)
        return model.confirmation
    }

    /** The Always On Display stayed black until the user found "Reapply": Android tells it about a wallpaper only when one is applied. */
    @Test fun `a wallpaper in use is applied again after its update`() {
        install(ambient = false)
        switchModuleOn()
        applied = earth.service(0)
        val next = update()
        assertEquals(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER, next?.action)
        @Suppress("DEPRECATION") // The typed getter needs Android 13.
        assertEquals(earth.service(0), next?.getParcelableExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT))
    }

    @Test fun `other wallpapers are not applied by their update`() {
        install(ambient = false)
        applied = SuperWallpaper.MARS.service(0)
        assertNull(update())
        applied = null
        assertNull(update())
    }

    @Test fun `without the update nothing is applied again`() {
        install(ambient = false)
        applied = earth.service(0)
        InstallerSession.answer = PackageInstaller.STATUS_FAILURE_ABORTED // the user said no
        assertNull(update())
    }

    private fun status(): Status {
        val model = MainViewModel(app)
        model.refresh()
        waitUntil { model.items.isNotEmpty() }
        return model.items.single { it.wallpaper == earth }.status
    }

    /** All of them once read "converted by an older version of this app". */
    @Test fun `the card knows why a wallpaper needs an update`() {
        install(ambient = false)
        assertEquals(Status.READY, status())
        install(ambient = true)
        assertEquals(Status.WITH_AOD, status())
        switchModuleOn()
        assertEquals(Status.READY, status())
        install(ambient = false)
        assertEquals(Status.WITHOUT_AOD, status())
        install(ambient = false, isOld = true)
        assertEquals(Status.OUTDATED, status())
    }

    @Implements(WallpaperManager::class)
    class Wallpapers {
        private val info get() = applied?.let { Shadow.newInstanceOf(WallpaperInfo::class.java) }
        @Implementation fun getWallpaperInfo() = info
        @Implementation fun getWallpaperInfo(@Suppress("UNUSED_PARAMETER") which: Int) = info
    }

    @Implements(WallpaperInfo::class)
    class Info {
        @Implementation fun getComponent() = applied
    }

    private companion object {
        var applied: ComponentName? = null
    }
}

/** Robolectric's Android has an older copy of the library that the converter writes APKs with. */
class OwnZipLibrary(test: Class<*>) : RobolectricTestRunner(test) {
    override fun createClassLoaderConfig(method: FrameworkMethod): InstrumentationConfiguration =
        InstrumentationConfiguration.Builder(super.createClassLoaderConfig(method))
            .doNotAcquirePackage("org.apache.commons.compress")
            .doNotAcquireClass("org.apache.commons.compress.archivers.zip.ZipFile") // only by this it knows its own setup from the other tests'
            .build()
}

private const val KEYSTORE = "AndroidKeyStore"

/** The keys of the wallpaper's maker and of this phone, made by the JDK's keytool for each test run. */
private val keys by lazy {
    val file = Files.createTempDirectory("keys").resolve("keys.p12").toFile()
    for (name in listOf("maker", "phone")) {
        val exit = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-keystore", file.path, "-storetype", "PKCS12",
            "-alias", name, "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "2", "-storepass", "password", "-dname", "CN=$name",
        ).inheritIO().start().waitFor()
        check(exit == 0) { "keytool failed" }
    }
    KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, "password".toCharArray()) } }
        .also { file.parentFile!!.deleteRecursively() }
}
private fun keyOf(name: String) = keys.getKey(name, "password".toCharArray()) as PrivateKey
private fun certificateOf(name: String) = keys.getCertificate(name) as X509Certificate

/** Android's own keystore, which does not exist on a computer, with one key under every name. */
private class Keys : Provider(KEYSTORE, 1.0, "") {
    init {
        put("KeyStore.$KEYSTORE", OneKey::class.java.name)
    }
}

class OneKey : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key = keyOf("phone")
    override fun engineGetCertificate(alias: String): Certificate = certificateOf("phone")
    override fun engineGetCertificateChain(alias: String) = arrayOf(engineGetCertificate(alias))
    override fun engineGetCertificateAlias(certificate: Certificate) = null
    override fun engineGetCreationDate(alias: String) = Date()
    override fun engineContainsAlias(alias: String) = true
    override fun engineIsKeyEntry(alias: String) = true
    override fun engineIsCertificateEntry(alias: String) = false
    override fun engineAliases() = Collections.emptyEnumeration<String>()
    override fun engineSize() = 1
    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    override fun engineStore(stream: OutputStream, password: CharArray?) = Unit
    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) = Unit
    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) = Unit
    override fun engineSetCertificateEntry(alias: String, certificate: Certificate) = Unit
    override fun engineDeleteEntry(alias: String) = Unit
}
