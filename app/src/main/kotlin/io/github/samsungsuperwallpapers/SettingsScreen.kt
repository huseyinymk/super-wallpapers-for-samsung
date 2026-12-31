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

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** What the user can do on the settings screen. */
interface SettingsActions {
    fun back()
    fun open(link: Link)
    fun openWebsite()
    fun checkUpdates()
    fun switchUpdateCheck(on: Boolean)
    fun chooseNight(mode: Int)
    fun chooseHours(hours: Hours)
    fun chooseAnimations(mode: Int)
    fun chooseRefreshRate(rate: Int)
    fun chooseResolution(width: Int)
    fun switchRootAod(on: Boolean)
    fun chooseLanguage(tag: String?)
    fun reportProblem()
    fun openAodSettings()
}

/**
 * @param checksUpdates whether the app looks for a newer version on every start
 * @param rootAod whether the always-on display with root is on, or null on phones that need no root for it
 * @param language the tag of the chosen language, or null for the one of the phone
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    version: String,
    updateCheck: UpdateCheck,
    update: Release?,
    checksUpdates: Boolean,
    hasWallpaperOnAod: Boolean,
    rootAod: Boolean?,
    night: Int,
    hours: Hours,
    animations: Int,
    refreshRate: Limit,
    resolution: Limit,
    language: String?,
    actions: SettingsActions,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_about), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(actions::back) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            About(version, updateCheck, update, checksUpdates, actions) { scroll.isScrollInProgress }
            Settings(night, hours, animations, refreshRate, resolution, language, actions)
            if (hasWallpaperOnAod) AodCard(actions::openAodSettings)
            if (rootAod != null) RootAodCard(rootAod, actions::switchRootAod)
        }
    }
}

@Composable
private fun About(
    version: String,
    updateCheck: UpdateCheck,
    update: Release?,
    checksUpdates: Boolean,
    actions: SettingsActions,
    isBusy: () -> Boolean,
) = SectionCard {
    Row(Modifier.padding(20.dp, 20.dp, 20.dp, 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Logo(Modifier.size(64.dp), isBusy)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.version, version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val blue = if (isSystemInDarkTheme()) Color(0xFF6EA8FF) else Color(0xFF0B57D0)
    SettingRow({ SiteLogo(Modifier.size(24.dp), isBusy) }, stringResource(R.string.my_projects), color = blue, onClick = actions::openWebsite)
    SettingRow(R.drawable.ic_github, stringResource(R.string.app_name), color = blue) { actions.open(Link.SOURCE) }
    SettingRow(R.drawable.ic_github, "Hüseyin [YMK]", color = blue) { actions.open(Link.DEVELOPER) }
    LicenseRow(R.drawable.ic_document, R.string.license, "LICENSE")
    LicenseRow(R.drawable.ic_library, R.string.third_party_notices, "THIRD-PARTY-NOTICES.md", "Apache-2.0.txt")
    Row(Modifier.padding(20.dp, 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_license), null, Modifier.size(24.dp))
        Column {
            for (line in listOf("Copyright © 2026 Hüseyin Yamakoğlu", stringResource(R.string.license_notice))) {
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    SwitchRow(R.drawable.ic_update, stringResource(R.string.check_at_start), checksUpdates, actions::switchUpdateCheck)
    UpdateButton(updateCheck, update, actions::checkUpdates)
}

/** Shows [files], which go with every copy of the app. */
@Composable
private fun LicenseRow(@DrawableRes icon: Int, @StringRes name: Int, vararg files: String) {
    var isReading by rememberSaveable { mutableStateOf(false) }
    SettingRow(icon, stringResource(name)) { isReading = true }
    if (isReading) LicenseDialog(files) { isReading = false }
}

/** Tells the result of the check itself; a newer version has its own dialog. */
@Composable
private fun UpdateButton(check: UpdateCheck, update: Release?, checkNow: () -> Unit) =
    Button(checkNow, WIDE, enabled = check != UpdateCheck.RUNNING) {
        if (check == UpdateCheck.RUNNING) {
            val checking = stringResource(R.string.checking)
            CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = checking }, strokeWidth = 3.dp)
            return@Button
        }
        when {
            update != null -> ButtonLabel(R.drawable.ic_update, stringResource(R.string.update_available, update.version))
            check == UpdateCheck.FAILED -> ButtonLabel(R.drawable.ic_refresh, stringResource(R.string.check_failed))
            check == UpdateCheck.DONE -> ButtonLabel(R.drawable.ic_check, stringResource(R.string.up_to_date))
            else -> ButtonLabel(R.drawable.ic_refresh, stringResource(R.string.check_updates))
        }
    }

@Composable
private fun Settings(
    night: Int,
    hours: Hours,
    animations: Int,
    refreshRate: Limit,
    resolution: Limit,
    language: String?,
    actions: SettingsActions,
) = SectionCard(PaddingValues(vertical = 6.dp)) {
    var choosingNight by rememberSaveable { mutableStateOf(false) }
    var choosingAnimations by rememberSaveable { mutableStateOf(false) }
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    var choosingHours by rememberSaveable { mutableStateOf(false) }
    val nights = listOf(
        WallpaperSettings.NIGHT_ALWAYS to stringResource(R.string.always_night),
        WallpaperSettings.NIGHT_NEVER to stringResource(R.string.always_day),
        WallpaperSettings.NIGHT_AS_DARK_MODE to stringResource(R.string.night_dark_mode),
        WallpaperSettings.NIGHT_BY_CLOCK to stringResource(R.string.night_clock),
    )
    val movements = listOf(
        WallpaperSettings.ANIMATIONS_ON to stringResource(R.string.animations_on),
        WallpaperSettings.ANIMATIONS_OFF to stringResource(R.string.animations_off),
        WallpaperSettings.ANIMATIONS_AS_ANDROID to stringResource(R.string.animations_as_android),
    )
    val languages = listOf(null to stringResource(R.string.same_as_phone)) + AppLanguage.TAGS.map { it to AppLanguage.nameOf(it) }

    // Older versions of Android do not let the wallpapers set this.
    if (Build.VERSION.SDK_INT >= 31) {
        val value = nights.first { it.first == night }.second
        val range = if (night == WallpaperSettings.NIGHT_BY_CLOCK) " (${timeText(hours.day)} – ${timeText(hours.night)})" else ""
        SettingRow(R.drawable.ic_night, stringResource(R.string.day_night), value + range) { choosingNight = true }
    }
    SettingRow(R.drawable.ic_animation, stringResource(R.string.animations), movements.first { it.first == animations }.second) {
        choosingAnimations = true
    }
    LimitRow(R.drawable.ic_refresh_rate, R.string.refresh_rate, refreshRate, { "$it Hz" }, actions::chooseRefreshRate)
    LimitRow(R.drawable.ic_resolution, R.string.resolution, resolution, ::resolutionName, actions::chooseResolution)
    SettingRow(R.drawable.ic_language, stringResource(R.string.language), languages.first { it.first == language }.second) {
        choosingLanguage = true
    }
    SettingRow(R.drawable.ic_report, stringResource(R.string.report_problem), onClick = actions::reportProblem)

    if (choosingNight) {
        ChoiceDialog(stringResource(R.string.day_night), nights, night, { choosingNight = false }) {
            actions.chooseNight(it)
            choosingHours = it == WallpaperSettings.NIGHT_BY_CLOCK
        }
    }
    if (choosingHours) HoursDialog(hours, { choosingHours = false }, actions::chooseHours)
    if (choosingAnimations) {
        ChoiceDialog(stringResource(R.string.animations), movements, animations, { choosingAnimations = false }, actions::chooseAnimations)
    }
    if (choosingLanguage) {
        ChoiceDialog(stringResource(R.string.language), languages, language, { choosingLanguage = false }, actions::chooseLanguage)
    }
}

/** As Samsung's own settings call them. */
private fun resolutionName(width: Int) = mapOf(720 to "HD+", 1080 to "FHD+", 1440 to "WQHD+")[width] ?: "${width}p"

/** Not shown where the phone leaves no choice. */
@Composable
private fun LimitRow(@DrawableRes icon: Int, @StringRes title: Int, limit: Limit, nameOf: (Int) -> String, choose: (Int) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val options = listOf(0 to "${stringResource(R.string.same_as_phone)} (${nameOf(limit.phone)})") +
        (limit.lower + limit.chosen).filter { it > 0 }.distinct().map { it to nameOf(it) }
    if (options.size == 1) return
    SettingRow(icon, stringResource(title), options.first { it.first == limit.chosen }.second) { choosing = true }
    if (choosing) ChoiceDialog(stringResource(title), options, limit.chosen, { choosing = false }, choose)
}

/** Only shown on phones that can do it. */
@Composable
private fun AodCard(openSettings: () -> Unit) = SectionCard {
    Column(Modifier.padding(20.dp, 20.dp, 20.dp, 0.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.aod_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.aod_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Button(openSettings, WIDE) { ButtonLabel(R.drawable.ic_settings, stringResource(R.string.aod_settings)) }
}

/** Only shown on Samsung phones that cannot do it by themselves. */
@Composable
private fun RootAodCard(isOn: Boolean, switch: (Boolean) -> Unit) = SectionCard {
    Row(
        Modifier.toggleable(isOn, role = Role.Switch, onValueChange = switch).padding(20.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.root_aod), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.root_aod_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(isOn, onCheckedChange = null)
    }
}

@Composable
private fun SectionCard(padding: PaddingValues = PaddingValues(), content: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.widthIn(max = 600.dp).fillMaxWidth(),
    shape = RoundedCornerShape(26.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
) { Column(Modifier.padding(padding), content = content) }

/** A row to tap, with the current [value] below its name. */
@Composable
private fun SettingRow(@DrawableRes icon: Int, name: String, value: String? = null, color: Color = Color.Unspecified, onClick: () -> Unit) =
    SettingRow({ Icon(painterResource(icon), null, Modifier.size(24.dp)) }, name, value, color, onClick)

@Composable
private fun SettingRow(
    icon: @Composable () -> Unit,
    name: String,
    value: String? = null,
    color: Color = Color.Unspecified,
    onClick: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(20.dp, 10.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    icon()
    Column {
        Text(name, color = color, style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(@DrawableRes icon: Int, name: String, isOn: Boolean, switch: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = switch).heightIn(min = 52.dp).padding(20.dp, 10.dp),
    Arrangement.spacedBy(16.dp),
    Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(24.dp))
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(isOn, onCheckedChange = null)
}

private val WIDE = Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 20.dp).heightIn(min = 48.dp)
