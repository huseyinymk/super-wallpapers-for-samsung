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
import android.app.WallpaperManager
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.service.wallpaper.WallpaperService
import android.view.Display
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.samsungsuperwallpapers.converter.ConversionException
import io.github.samsungsuperwallpapers.converter.WallpaperConverter
import io.github.samsungsuperwallpapers.xposed.AodModule
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.xmlpull.v1.XmlPullParser

enum class Status {
    MISSING,
    /** Only the maker's own app is installed. */
    ORIGINAL,
    /** Signed by somebody else: a port, or converted by an earlier installation of this app. */
    FOREIGN,
    /** Converted by an older version of this app. */
    OUTDATED,
    /** Converted before the module for the Always On Display was in use, which does not show it like this. */
    WITHOUT_AOD,
    /** Converted for the module, which is not in use any more. Android refuses to show it like this. */
    WITH_AOD,
    READY,
    ACTIVE,
}

data class WallpaperItem(
    val wallpaper: SuperWallpaper,
    val status: Status,
    val preview: ImageBitmap? = null,
    /** One picture per landing position or style, null until it is loaded; empty when there is nothing to choose. */
    val choices: List<ImageBitmap?> = emptyList(),
    /** Which of the [choices]. */
    val position: Int = 0,
    val brightness: Brightness = Brightness(),
    /** When the package was installed or updated; its pictures stay the same until then. */
    val installed: Long = 0,
    /** When it was installed for the first time. */
    val added: Long = 0,
) {
    val hasStyles get() = wallpaper.styles.size > 1
    val picture get() = if (hasStyles) choices.getOrNull(position) else preview
    val isComplete get() = picture != null && null !in choices
}

enum class UpdateCheck { NOT_YET, RUNNING, DONE, FAILED }

/** Something to tell the user, the file or wallpaper it is about, and a page that helps. */
data class Message(@param:StringRes val text: Int, val about: String? = null, val link: Link? = null)

/** A link that the server knows at another [address] than the app. [answer] tells whether the user confirmed that. */
class Move(val expected: String, val address: String, val answer: (Boolean) -> Unit)

/** A limit for the wallpapers below what the [phone] does. [chosen] is 0 for none, "the same as the phone". */
class Limit(val chosen: Int, val phone: Int, val lower: List<Int>)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    private val packages = app.packageManager
    private val settings = WallpaperSettings(app)

    /** Whether the user sees this app, with no question of Android in front of it. */
    val isInFront = MutableStateFlow(false)
    private val changes = PackageChanges(app, isInFront) { confirmation = it }
    private val thumbnails = Thumbnails(app)

    val version: String = packages.getPackageInfo(app.packageName, 0).versionName.orEmpty()

    /** A dialog of Android or a page that waits to be shown. It can only be opened while the app is visible. */
    var confirmation by mutableStateOf<Intent?>(null)

    /** What to open when the work is done. */
    private var next: Intent? = null

    /** Empty until the state of the phone is known. */
    var items by mutableStateOf(emptyList<WallpaperItem>())
        private set

    /** What is being done right now, or null. */
    @get:StringRes var busy by mutableStateOf<Int?>(null)
        private set

    /** Which of several files is being worked on, such as "2/6". */
    var progress by mutableStateOf<String?>(null)
        private set

    /** What the user has not read yet: several files can fail one after the other. */
    private val messages = mutableStateListOf<Message>()
    val message get() = messages.firstOrNull()

    fun show(message: Message) {
        messages += message
    }

    /** Only this one: a second tap on its button must not close the next one unread. */
    fun close(message: Message) {
        if (messages.firstOrNull() === message) messages.removeAt(0)
    }

    var night by mutableIntStateOf(settings.night)
        private set

    var hours by mutableStateOf(settings.hours)
        private set

    var animations by mutableIntStateOf(settings.animations)
        private set

    private var maxRefreshRate by mutableIntStateOf(settings.refreshRate)
    private var maxWidth by mutableIntStateOf(settings.resolution)

    private val displays = app.getSystemService(DisplayManager::class.java)
    private val display = displays.getDisplay(Display.DEFAULT_DISPLAY)

    /** The highest rate seen so far: many displays slow down while nothing moves. */
    private var phoneRefreshRate by mutableIntStateOf(display.refreshRate.roundToInt())
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(id: Int) {
            phoneRefreshRate = maxOf(phoneRefreshRate, display.refreshRate.roundToInt())
        }

        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
    }

    init {
        displays.registerDisplayListener(displayListener, null)
    }

    override fun onCleared() = displays.unregisterDisplayListener(displayListener)

    /** In frames per second. */
    val refreshRate get() = Limit(maxRefreshRate, phoneRefreshRate, if (display.supportedModes.any { it.refreshRate > 61 }) listOf(60, 30) else listOf(30))

    /** In pixels of width. The user can change the resolution of the phone meanwhile. */
    val resolution: Limit
        get() {
            val width = Resources.getSystem().displayMetrics.run { minOf(widthPixels, heightPixels) }
            return Limit(maxWidth, width, listOf(1080, 720).filter { it < width })
        }

    /** A newer version of this app, and whether the user is looking at it. */
    var update by mutableStateOf<Release?>(null)
        private set
    var showsUpdate by mutableStateOf(false)

    var updateCheck by mutableStateOf(UpdateCheck.NOT_YET)
        private set

    private var job: Job? = null
    private var refreshJob: Job? = null

    /** The installer does not always report back when the user walks away from it, so waiting for it can be ended. */
    val canCancel get() = busy == R.string.installing || busy == R.string.removing

    val mayInstall get() = changes.mayInstall

    /** Whether the app looks for a newer version on every start. */
    var checksUpdates by mutableStateOf(settings.checksUpdates)
        private set

    /** The question whether a link moved, or null. */
    var move by mutableStateOf<Move?>(null)
        private set
    private val oneMove = Mutex()
    private var opening: Job? = null

    init {
        if (checksUpdates) checkUpdates(silently = true) // may begin at once, so what it needs has to stand above
    }

    /**
     * One UI can show the lock screen wallpaper on the always-on display. Samsung's list of features tells it. The setting
     * for it is a weaker sign: a phone that only learnt this from [AodModule] can have it too.
     */
    val hasWallpaperOnAod = when (val number = samsungFeature(AodModule.FULL_SCREEN)) {
        null -> hasAodSetting()
        else -> number > 0
    }

    private fun hasAodSetting() = try {
        Settings.System.getString(context.contentResolver, "aod_show_lockscreen_wallpaper") != null
    } catch (e: SecurityException) {
        true // Android knows the setting but keeps it from apps.
    }

    /** The number in Samsung's list, or null when it is not there. */
    private fun samsungFeature(name: String): Int? = try {
        val type = Class.forName("com.samsung.android.feature.SemFloatingFeature")
        val number = type.getMethod("getInt", String::class.java, Int::class.java).invoke(type.getMethod("getInstance").invoke(null), name, -1) as Int
        number.takeIf { it >= 0 }
    } catch (e: ReflectiveOperationException) {
        null
    }

    /** A Samsung phone that cannot show wallpapers on the always-on display by itself. With root it may learn it. */
    val canAddAod = Build.MANUFACTURER.equals("samsung", ignoreCase = true) && !hasWallpaperOnAod

    private fun isAllowed(permission: String) = packages.checkPermission(permission, context.packageName) == PackageManager.PERMISSION_GRANTED

    /** Whether [AodModule] shows wallpapers there in Android's own way. They have to be made for it. */
    val usesAmbientMode = canAddAod && isAllowed(AodModule.AMBIENT_WALLPAPER)

    /** Whether [AodModule] works in the system of such a phone. */
    val hasAodModule = usesAmbientMode || canAddAod && isAllowed(AodModule.SAMSUNGS_WAY)

    private var isOfferOpen by mutableStateOf(canAddAod && !hasAodModule && !settings.hidesRootAod)

    /** Whether to offer that right now. */
    val offersRootAod get() = isOfferOpen && !RootAod.isEnabled

    /** How often the phone has been started. */
    private val starts = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** What the user wants, or null to ask for the restart that an enabled module waits for, unless one did not help. */
    private var restartAnswer by mutableStateOf(if (settings.restartAskedAt in listOf(-1, starts)) null else false)

    /** Whether the phone has to restart for a change of it. */
    val needsRestart get() = restartAnswer ?: (canAddAod && !hasAodModule && RootAod.isEnabled)

    init {
        if (hasAodModule) settings.restartAskedAt = -1
    }

    fun closeRootAodOffer(forever: Boolean) {
        isOfferOpen = false
        if (forever) settings.hidesRootAod = true
    }

    fun switchRootAod(on: Boolean) {
        if (on == RootAod.isEnabled) { // The user did it in Vector, so only the restart is missing.
            restartAnswer = true
            return
        }
        work {
            when (withContext(Dispatchers.IO) { RootAod.switch(on, context.packageName) }) {
                RootAod.Result.DONE -> restartAnswer = true
                RootAod.Result.NO_ROOT -> show(Message(if (on) R.string.error_no_root else R.string.error_no_root_off))
                RootAod.Result.NO_VECTOR -> show(Message(R.string.error_no_vector, link = Link.VECTOR))
            }
        }
    }

    fun postponeRestart() {
        restartAnswer = false
        if (RootAod.isEnabled) settings.restartAskedAt = starts // the restart after switching it off is not one that has to help
    }

    fun restartPhone() = work {
        if (!withContext(Dispatchers.IO) { RootAod.restart() }) show(Message(R.string.error_restart))
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val known = items.associateBy { it.wallpaper }
            val loaded = withContext(Dispatchers.IO) { SuperWallpaper.entries.map { at(load(it, known[it]), settings.position(it)) } }
                .sortedWith(compareBy({ it.status == Status.MISSING }, { -it.added })) // the newest one first
            items = loaded.map { item ->
                val position = settings.position(item.wallpaper) // may have changed meanwhile
                (if (position == item.position) item else at(item, position)).copy(brightness = settings.brightness(item.wallpaper))
            }
            for (item in items) {
                if (item.installed == 0L || item.isComplete) continue
                launch {
                    val withPictures = withContext(Dispatchers.IO) { loadPictures(item) }
                    update(item.wallpaper) { it.copy(preview = withPictures.preview, choices = withPictures.choices) }
                }
            }
        }
    }

    private fun update(wallpaper: SuperWallpaper, change: (WallpaperItem) -> WallpaperItem) {
        items = items.map { if (it.wallpaper == wallpaper) change(it) else it }
    }

    /** Opens the page of [link], with [values] for its form. */
    fun open(link: Link, values: Map<String, String> = emptyMap()) {
        if (opening?.isActive == true) return // a second tap while the server is asked
        opening = viewModelScope.launch {
            val page = (find(link) ?: return@launch).toUri().buildUpon()
            for ((name, value) in values) page.appendQueryParameter(name, value)
            confirmation = Intent(Intent.ACTION_VIEW, page.build())
        }
    }

    /**
     * The address of [link]: the known one, or a new one from the server when the user confirms it, or null when they do not.
     * @param silently whether to be quiet about a new address that the user did not confirm before
     */
    private suspend fun find(link: Link, silently: Boolean = false): String? {
        val known = settings.address(link)
        val answer = viewModelScope.async(Dispatchers.IO) { link.ask() } // goes on by itself when nobody waits for it any more
        val address = withTimeoutOrNull(Link.PATIENCE.toLong()) { answer.await() }
        if (address == null || Link.same(address, known)) return known
        if (!Link.same(address, link.address)) {
            if (silently && address == settings.refusedAddress(link)) return null
            if (!oneMove.withLock { isConfirmed(known, address) }) {
                settings.refuseAddress(link, address)
                return null
            }
        }
        settings.setAddress(link, address)
        return address
    }

    private suspend fun isConfirmed(known: String, address: String): Boolean {
        val answer = CompletableDeferred<Boolean>()
        move = Move(Updates.pageOf(known), Updates.pageOf(address), answer::complete)
        return answer.await().also { move = null }
    }

    /** On every start [silently]: without bothering the user when there is nothing new or no internet. */
    fun checkUpdates(silently: Boolean = false) {
        if (updateCheck == UpdateCheck.RUNNING) return
        updateCheck = UpdateCheck.RUNNING
        viewModelScope.launch {
            val result = try {
                val address = find(Link.UPDATES, silently) ?: settings.address(Link.UPDATES)
                update = withContext(Dispatchers.IO) { Updates.after(version, address) }
                showsUpdate = update != null
                UpdateCheck.DONE
            } catch (e: IOException) {
                UpdateCheck.FAILED
            }
            updateCheck = if (silently && update == null) UpdateCheck.NOT_YET else result
        }
    }

    /** Replaces this app by [release]. Android ends the app when that succeeds. */
    fun upgrade(release: Release) = work {
        busy = R.string.downloading
        val apk = File(context.cacheDir, "upgrade.apk")
        try {
            withContext(Dispatchers.IO) { Updates.download(release, apk) }
        } catch (e: IOException) {
            show(Message(R.string.error_update))
            return@work
        }
        busy = R.string.installing
        install(apk, context.packageName)
    }

    /** Converts and installs the APKs the user picked. A file that fails does not stop the others. */
    fun addFiles(uris: List<Uri>) = work {
        for ((index, uri) in uris.withIndex()) {
            if (uris.size > 1) progress = "${index + 1}/${uris.size}"
            attempt(about = { fileName(uri) }) { addFile(uri) }
        }
    }

    private suspend fun addFile(uri: Uri) {
        busy = R.string.working
        val copy = File(context.cacheDir, "picked.apk")
        try {
            withContext(Dispatchers.IO) {
                val input = try {
                    context.contentResolver.openInputStream(uri)
                } catch (e: SecurityException) {
                    throw IOException(e)
                }
                (input ?: throw IOException("No data")).use { copy.outputStream().use(it::copyTo) }
            }
            val wallpaper = SuperWallpaper.of(packages.getPackageArchiveInfo(copy.path, 0)?.packageName)
            if (wallpaper == null) show(Message(R.string.error_not_supported, fileName(uri))) else convertAndInstall(wallpaper, copy)
        } finally {
            copy.delete()
        }
    }

    private fun fileName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: SecurityException) {
        null
    }

    /** Converts what is installed: Xiaomi's app, or a wallpaper from an older version of this app. */
    fun convertInstalled(wallpaper: SuperWallpaper) = work {
        val isOriginal = status(wallpaper) == Status.ORIGINAL
        val source = if (isOriginal) wallpaper.originalPackage else wallpaper.packageName
        val isInstalled = convertAndInstall(wallpaper, File(packages.getApplicationInfo(source, 0).sourceDir))
        if (isOriginal && isInstalled) changes.uninstall(source)
    }

    fun remove(wallpaper: SuperWallpaper) = work {
        busy = R.string.removing
        val name = if (status(wallpaper) == Status.ORIGINAL) wallpaper.originalPackage else wallpaper.packageName
        val manager = WallpaperManager.getInstance(context)
        val isInUse = manager.wallpaperInfo?.packageName == name
        if (changes.uninstall(name) == PackageInstaller.STATUS_SUCCESS && isInUse) LockScreen.restore(manager)
    }

    fun cancel() {
        if (canCancel) job?.cancel()
    }

    /** Android's own screen, because no app may apply a live wallpaper by itself. */
    fun screenToApply(wallpaper: SuperWallpaper, position: Int = settings.position(wallpaper)): Intent =
        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, wallpaper.service(position))

    fun setPosition(wallpaper: SuperWallpaper, position: Int) {
        settings.setPosition(wallpaper, position)
        update(wallpaper) { at(it, position) }
    }

    fun setBrightness(wallpaper: SuperWallpaper, brightness: Brightness) {
        settings.setBrightness(wallpaper, brightness)
        update(wallpaper) { it.copy(brightness = brightness) }
    }

    /** [item] with another choice. Of several wallpapers in one package, only the chosen one can be the active one. */
    private fun at(item: WallpaperItem, position: Int) = item.copy(
        position = position,
        status = if (item.status < Status.READY) item.status else if (isActive(item.wallpaper, position)) Status.ACTIVE else Status.READY,
    )

    fun switchUpdateCheck(on: Boolean) {
        checksUpdates = on
        settings.checksUpdates = on
    }

    fun chooseNight(mode: Int) {
        night = mode
        settings.night = mode
    }

    fun chooseHours(hours: Hours) {
        this.hours = hours
        settings.hours = hours
    }

    fun chooseAnimations(mode: Int) {
        animations = mode
        settings.animations = mode
    }

    fun chooseRefreshRate(rate: Int) {
        maxRefreshRate = rate
        settings.refreshRate = rate
    }

    fun chooseResolution(width: Int) {
        maxWidth = width
        settings.resolution = width
    }

    private suspend fun convertAndInstall(wallpaper: SuperWallpaper, source: File): Boolean {
        busy = R.string.converting
        val active = wallpaper.styles.indices.find { isActive(wallpaper, it) }
        val converted = File(context.cacheDir, "converted.apk")
        try {
            withContext(Dispatchers.IO) {
                val (key, certificate) = SigningKey.getOrCreate()
                val (shim, library) = listOf("shim.dex", "libSSW.so").map { name -> context.assets.open(name).use { it.readBytes() } }
                WallpaperConverter(shim, library, key, certificate)
                    .convert(source, converted, context.cacheDir, wallpaper.label, wallpaper.packageName, wallpaper.serviceLabels, usesAmbientMode,
                        icon = if (wallpaper == SuperWallpaper.FLYME) Thumbnails.flymeIcon(source) else null,
                        aodService = wallpaper.singleService,
                    )
            }
            busy = R.string.installing
            // Android does not replace a package by one with another signature.
            val replaces = status(wallpaper) == Status.FOREIGN
            if (replaces && changes.uninstall(wallpaper.packageName) != PackageInstaller.STATUS_SUCCESS) return false
            val isInstalled = install(converted, wallpaper.packageName, wallpaper.title, if (replaces) R.string.error_only_removed else null)
            // An update leaves it in use, but the Always On Display only learns about a wallpaper when it is applied.
            if (isInstalled && active != null) next = screenToApply(wallpaper, active)
            return isInstalled
        } finally {
            converted.delete()
        }
    }

    /** @param aborted the message for when the user says no */
    private suspend fun install(apk: File, packageName: String, about: String? = null, @StringRes aborted: Int? = null): Boolean {
        val status = withContext(Dispatchers.IO) { changes.install(apk, packageName) }
        val text = when (status) {
            PackageInstaller.STATUS_SUCCESS -> null
            PackageInstaller.STATUS_FAILURE_ABORTED -> aborted
            PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.error_blocked
            PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.error_storage
            PackageChanges.NO_ANSWER -> R.string.error_no_answer
            else -> R.string.error_install
        }
        if (text != null) show(Message(text, about))
        return status == PackageInstaller.STATUS_SUCCESS
    }

    private fun work(block: suspend () -> Unit) {
        if (busy != null) return
        busy = R.string.working
        job = viewModelScope.launch {
            try {
                // Left over when the app was closed in the middle of its work.
                context.cacheDir.listFiles { file -> file.extension == "apk" }?.forEach(File::delete)
                attempt(about = { null }, block)
            } finally {
                busy = null
                progress = null
                confirmation = next
                next = null
                refresh()
            }
        }
    }

    /** Runs [block] and turns its failure into a message. */
    private suspend fun attempt(about: () -> String?, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ConversionException) {
            val text = when (e.reason) {
                ConversionException.Reason.NOT_ORIGINAL -> R.string.error_not_original
                ConversionException.Reason.NOT_ARM64 -> R.string.error_not_arm64
                ConversionException.Reason.UNSUPPORTED_VERSION -> R.string.error_unsupported_version
            }
            show(Message(text, about()))
        } catch (e: IOException) {
            show(Message(R.string.error_storage, about()))
        } catch (e: PackageManager.NameNotFoundException) {
            // Removed in the meantime; the refresh afterwards shows it.
        } catch (e: SecurityException) { // such as on a phone whose owner does not allow new apps
            show(Message(R.string.error_blocked, about()))
        } catch (e: GeneralSecurityException) {
            show(Message(R.string.error_unexpected, about()))
        } catch (e: ProviderException) { // the Android Keystore does not answer
            show(Message(R.string.error_unexpected, about()))
        }
    }

    private fun status(wallpaper: SuperWallpaper): Status {
        val (signer, apk) = installed(wallpaper.packageName) ?: return when (val original = installed(wallpaper.originalPackage)?.first) {
            null -> Status.MISSING
            else -> if (isOriginal(wallpaper, original) || isOurs(original)) Status.ORIGINAL else Status.MISSING
        }
        return try {
            when {
                !isOurs(signer) -> Status.FOREIGN
                WallpaperConverter.isUpToDate(apk, usesAmbientMode) -> Status.READY // or ACTIVE, see `at`
                !WallpaperConverter.isUpToDate(apk, !usesAmbientMode) -> Status.OUTDATED
                else -> if (usesAmbientMode) Status.WITHOUT_AOD else Status.WITH_AOD
            }
        } catch (e: IOException) {
            Status.MISSING // removed while its APK was being read
        }
    }

    /** The maker of the Flyme port also made ports of Xiaomi's wallpapers, and those cannot be converted. */
    private fun isOriginal(wallpaper: SuperWallpaper, signer: ByteArray) =
        if (wallpaper == SuperWallpaper.FLYME) WallpaperConverter.isPort(signer) else WallpaperConverter.isXiaomi(signer)

    /** The signer and the APK of a package, or null when it is not installed. */
    private fun installed(packageName: String): Pair<ByteArray, File>? = try {
        val info = packages.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signer = info.signingInfo?.apkContentsSigners?.singleOrNull()?.toByteArray() ?: ByteArray(0)
        signer to File(info.applicationInfo!!.sourceDir.orEmpty())
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private fun isOurs(signer: ByteArray) = signer.isNotEmpty() && signer.contentEquals(SigningKey.existingCertificate?.encoded)

    private fun isActive(wallpaper: SuperWallpaper, position: Int): Boolean {
        val manager = WallpaperManager.getInstance(context)
        val active = if (Build.VERSION.SDK_INT >= 34) {
            listOf(WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK).map(manager::getWallpaperInfo)
        } else {
            listOf(manager.wallpaperInfo)
        }
        return active.any { it?.component == wallpaper.service(position) }
    }

    /** Everything but the pictures, which take longer; [known] keeps those that are still right. */
    private fun load(wallpaper: SuperWallpaper, known: WallpaperItem?): WallpaperItem {
        val status = status(wallpaper)
        val info = try {
            packages.getPackageInfo(wallpaper.packageName, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return WallpaperItem(wallpaper, status)
        }
        return try {
            val installed = info.lastUpdateTime
            val count = wallpaper.styles.size.takeIf { it > 1 } ?: service(wallpaper).metaData?.getInt("desk_position_count") ?: 0
            WallpaperItem(
                wallpaper, status,
                preview = known?.preview?.takeIf { known.installed == installed },
                choices = known?.choices?.takeIf { known.installed == installed }
                    ?: if (count > 1) List(count) { null } else emptyList(),
                installed = installed,
                added = info.firstInstallTime,
            )
        } catch (e: PackageManager.NameNotFoundException) {
            WallpaperItem(wallpaper, status, added = info.firstInstallTime) // an old port without this service
        }
    }

    private fun loadPictures(item: WallpaperItem): WallpaperItem = try {
        val resources = packages.getResourcesForApplication(item.wallpaper.packageName)
        fun picture(id: Int?, name: String, height: Int) =
            if (id == null || id == 0) null else thumbnails.load(resources, id, "${item.wallpaper.name}-${item.installed}-$name", height)

        if (item.hasStyles) {
            item.copy(choices = item.choices.indices.map { picture(thumbnail(service(item.wallpaper, it)), "style$it", PREVIEW_HEIGHT) })
        } else {
            val metaData = service(item.wallpaper).metaData
            fun picture(name: String, height: Int) = picture(metaData?.getInt(name), name, height)
            item.copy(
                preview = picture("preview", PREVIEW_HEIGHT),
                choices = item.choices.indices.map { picture("home_small_preview_$it", LANDING_HEIGHT) },
            )
        }
    } catch (e: PackageManager.NameNotFoundException) {
        item
    }

    private fun service(wallpaper: SuperWallpaper, position: Int = 0) =
        packages.getServiceInfo(wallpaper.service(position), PackageManager.GET_META_DATA)

    /** The picture that a live wallpaper names for Android's own lists. */
    private fun thumbnail(service: ServiceInfo): Int? = service.loadXmlMetaData(packages, WallpaperService.SERVICE_META_DATA)?.use { xml ->
        while (xml.eventType != XmlPullParser.START_TAG) xml.next()
        xml.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "thumbnail", 0)
    }

    private companion object {
        // In pixels: what the cards need on a 600 dpi screen.
        const val PREVIEW_HEIGHT = 660
        const val LANDING_HEIGHT = 204
    }
}
