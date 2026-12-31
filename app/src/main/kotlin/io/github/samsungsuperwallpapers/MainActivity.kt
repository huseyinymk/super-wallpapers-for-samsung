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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.viewModels
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.samsungsuperwallpapers.xposed.AodModule
import java.util.Locale

class MainActivity : ComponentActivity(), MainActions, SettingsActions {
    private val model: MainViewModel by viewModels()
    private val picker = registerForActivityResult(OpenMultipleDocuments()) { if (it.isNotEmpty()) model.addFiles(it) }
    private var askPermission by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)

    /** Scales the whole app with the screen, so that it looks the same on a small and on a large phone, and sets its language. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val screen = base.resources.configuration
        val scale = (screen.smallestScreenWidthDp / REFERENCE_WIDTH_DP).coerceIn(0.7f, 1.1f)
        val changes = Configuration().apply {
            densityDpi = (screen.densityDpi * scale).toInt()
            if (Build.VERSION.SDK_INT < 33) AppLanguage.chosen(base)?.let { setLocale(Locale.forLanguageTag(it)) }
        }
        applyOverrideConfiguration(changes)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = resources.configuration.layoutDirection // the window stays when the language changes
        enableEdgeToEdge()
        showSettings = savedInstanceState?.getBoolean(SHOW_SETTINGS) ?: false
        setContent {
            AppTheme {
                val scroll = rememberLazyGridState() // survives a visit to the settings
                if (showSettings) {
                    BackHandler(onBack = ::back)
                    SettingsScreen(
                        model.version, model.updateCheck, model.update, model.checksUpdates, model.hasWallpaperOnAod, model.hasAodModule.takeIf { model.canAddAod },
                        model.night, model.hours, model.animations, model.refreshRate, model.resolution, AppLanguage.chosen(this), this,
                    )
                } else {
                    MainScreen(model.items, model.hasWallpaperOnAod || model.hasAodModule, this, scroll)
                }
                Dialogs()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(SHOW_SETTINGS, showSettings)
    }

    override fun onResume() {
        super.onResume()
        model.isInFront.value = true
        model.refresh() // The user may come back from the installer or from applying a wallpaper.
    }

    override fun onPause() {
        super.onPause()
        model.isInFront.value = false
    }

    @Composable
    private fun Dialogs() {
        LifecycleResumeEffect(model.confirmation) {
            model.confirmation?.let {
                model.confirmation = null
                open(it)
            }
            onPauseOrDispose {}
        }
        if (askPermission) {
            MessageDialog(Message(R.string.permission_needed), dismiss = { askPermission = false }, R.string.open_settings) {
                open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }
        // Android ends an installation that waits for an answer when the screen goes off.
        val view = LocalView.current
        SideEffect { view.keepScreenOn = model.busy != null }
        model.busy?.let { BusyDialog(it, model.progress, if (model.canCancel) model::cancel else null) }
        model.update?.takeIf { model.showsUpdate && model.busy == null && !askPermission }?.let { release ->
            UpdateDialog(release, dismiss = { model.showsUpdate = false }) { ifAllowed { model.upgrade(release) } }
        }
        model.move?.takeIf { model.busy == null }?.let { LinkDialog(it, ::openPage) }
        if (model.offersRootAod && model.busy == null && !model.showsUpdate && model.move == null) {
            RootAodDialog({ forever -> model.closeRootAodOffer(forever) }) { model.switchRootAod(true) }
        }
        // Before One UI 6.1 the module shows only wallpapers that were converted for it.
        if (model.needsRestart) RestartDialog((oneUi() ?: 0) < AodModule.ONE_UI_6_1, model::postponeRestart, model::restartPhone)
        model.message?.let { message ->
            val link = message.link
            if (link == null) MessageDialog(message, dismiss = { model.close(message) })
            else MessageDialog(message, dismiss = { model.close(message) }, R.string.get_vector) { open(link) }
        }
    }

    override fun pickFile() = ifAllowed {
        picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
    }

    override fun openDownloadPage(wallpaper: SuperWallpaper) = open(wallpaper.downloadPage)
    override fun convert(wallpaper: SuperWallpaper) = ifAllowed { model.convertInstalled(wallpaper) }
    override fun remove(wallpaper: SuperWallpaper) = model.remove(wallpaper)
    override fun setPosition(wallpaper: SuperWallpaper, position: Int) = model.setPosition(wallpaper, position)
    override fun setBrightness(wallpaper: SuperWallpaper, brightness: Brightness) = model.setBrightness(wallpaper, brightness)

    override fun openSettings() {
        showSettings = true
    }

    override fun back() {
        showSettings = false
    }

    override fun open(link: Link) = model.open(link)
    override fun openWebsite() = openPage(Link.WEBSITE)
    override fun checkUpdates() = model.checkUpdates()
    override fun switchUpdateCheck(on: Boolean) = model.switchUpdateCheck(on)
    override fun chooseNight(mode: Int) = model.chooseNight(mode)
    override fun chooseHours(hours: Hours) = model.chooseHours(hours)
    override fun chooseAnimations(mode: Int) = model.chooseAnimations(mode)
    override fun chooseRefreshRate(rate: Int) = model.chooseRefreshRate(rate)
    override fun chooseResolution(width: Int) = model.chooseResolution(width)
    override fun switchRootAod(on: Boolean) = model.switchRootAod(on)

    override fun chooseLanguage(tag: String?) {
        AppLanguage.choose(this, tag)
        if (Build.VERSION.SDK_INT < 33) recreate()
    }

    /** Opens GitHub's form with what is known about this phone. Nothing is sent until the user does it. */
    override fun reportProblem() = model.open(Link.REPORT, mapOf("device" to deviceDescription(), "app_version" to model.version))

    /** Samsung has no public way to its Always On Display page, so a later One UI may need the general settings. */
    override fun openAodSettings() {
        val page = Intent().setClassName("com.samsung.android.app.aodservice", "com.samsung.android.app.aodservice.settings.AODSettingsMain")
        try {
            startActivity(page)
        } catch (e: ActivityNotFoundException) {
            open(Intent(Settings.ACTION_SETTINGS))
        } catch (e: SecurityException) {
            open(Intent(Settings.ACTION_SETTINGS))
        }
    }

    override fun apply(wallpaper: SuperWallpaper) = open(model.screenToApply(wallpaper))

    /** Ask before the work starts. Android's own question in the middle of an installation is easy to get lost in. */
    private fun ifAllowed(action: () -> Unit) {
        if (model.mayInstall) action() else askPermission = true
    }

    private fun openPage(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            model.show(Message(R.string.error_no_app))
        }
    }

    private companion object {
        /** The screen the app was designed on. */
        const val REFERENCE_WIDTH_DP = 411f
        const val SHOW_SETTINGS = "showSettings"

        /** Such as "SM-S948B, Android 16, One UI 8.5". */
        fun deviceDescription(): String {
            val oneUi = oneUi()?.minus(90_000)?.let { ", One UI ${it / 10_000}.${it / 100 % 100}" }.orEmpty()
            return "${Build.MODEL}, Android ${Build.VERSION.RELEASE}$oneUi"
        }

        /** Such as 170500 for One UI 8.5, or null when this is not a Samsung phone. */
        fun oneUi(): Int? = try {
            Build.VERSION::class.java.getField("SEM_PLATFORM_INT").getInt(null)
        } catch (e: ReflectiveOperationException) {
            null
        }
    }
}
