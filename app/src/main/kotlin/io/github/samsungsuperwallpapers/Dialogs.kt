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

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import java.text.NumberFormat
import java.util.Calendar
import java.util.GregorianCalendar

/** Shows the licences and notices in [files], which are assets of the app. */
@Composable
fun LicenseDialog(files: Array<out String>, dismiss: () -> Unit) = AppDialog(dismiss, R.string.close to dismiss, scrolls = false) {
    val assets = LocalContext.current.assets
    val paragraphs = remember {
        files.flatMap { name ->
            val text = assets.open(name).bufferedReader().use { it.readLines() }.joinToString("\n")
            // The notices lose the signs of Markdown, and the licences their line breaks, which are too far apart for a phone.
            val isMarkdown = name.endsWith(".md")
            (if (isMarkdown) text.replace(Regex("(?m)^(#+|>) ?|`|\\[|]\\([^)]*\\)"), "") else text).trim().split(Regex("\n\\s*\n"))
                .map { if (isMarkdown) it else it.trim().replace(Regex("\\s+"), " ") }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // They are English in every language, so they run from left to right.
        items(paragraphs) { Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)) }
    }
}

/** Offers [release] and tells what it changes. */
@Composable
fun UpdateDialog(release: Release, dismiss: () -> Unit, upgrade: () -> Unit) =
    AppDialog(dismiss, R.string.install to upgrade, R.string.close to dismiss) {
        Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleLarge.trimmed())
        Spacer(Modifier.height(12.dp))
        Text(
            remember(release) { AnnotatedString.fromHtml(release.notes) },
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium.trimmed().copy(textDirection = TextDirection.Ltr), // English in every language
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

/** Tells, at every start until the user has enough of it, that root can add the always-on display. */
@Composable
fun RootAodDialog(close: (forever: Boolean) -> Unit, switchOn: () -> Unit) {
    var forever by rememberSaveable { mutableStateOf(false) }
    AppDialog({ close(forever) }, R.string.switch_on to { close(forever); switchOn() }, R.string.later to { close(forever) }) {
        Text(stringResource(R.string.root_aod), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleLarge.trimmed())
        Text(stringResource(R.string.root_aod_hint), style = MaterialTheme.typography.bodyLarge.trimmed())
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(forever, role = Role.Checkbox) { forever = it }.padding(vertical = 8.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Checkbox(forever, onCheckedChange = null)
            Text(stringResource(R.string.dont_show_again), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun RestartDialog(needsUpdate: Boolean, dismiss: () -> Unit, restart: () -> Unit) =
    AppDialog(dismiss, R.string.restart to { dismiss(); restart() }, R.string.later to dismiss) {
        Text(stringResource(R.string.restart_needed), style = MaterialTheme.typography.bodyLarge.trimmed())
        if (needsUpdate) Text(stringResource(R.string.restart_update), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge.trimmed())
    }

/** A message with one button, which closes the dialog and then does [action]. */
@Composable
fun MessageDialog(message: Message, dismiss: () -> Unit, @StringRes button: Int = R.string.ok, action: () -> Unit = {}) =
    AppDialog(
        dismiss,
        button to {
            dismiss()
            action()
        },
    ) {
        if (message.about != null) {
            Text(message.about, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium.trimmed())
        }
        Text(stringResource(message.text), style = MaterialTheme.typography.bodyLarge.trimmed())
    }

/** Asks whether a link really moved. Until the user confirms it, only the address the app knows can be opened. */
@Composable
fun LinkDialog(move: Move, openPage: (String) -> Unit) {
    var asksWhy by rememberSaveable { mutableStateOf(false) }
    val refuse = { move.answer(false) }
    AppDialog(refuse, R.string.confirm to { move.answer(true) }, R.string.cancel to refuse, R.string.more_information to { asksWhy = true }) {
        Row(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            // Green, because a change is nothing bad.
            Icon(painterResource(R.drawable.ic_attention), null, Modifier.size(28.dp), if (isSystemInDarkTheme()) Color(0xFF6DD58C) else Color(0xFF1E8E3E))
            Text(stringResource(R.string.link_changed), style = MaterialTheme.typography.titleLarge.trimmed())
        }
        val address = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
        val name = MaterialTheme.typography.bodyMedium
        val dim = MaterialTheme.colorScheme.onSurfaceVariant
        Text(stringResource(R.string.link_expected), color = dim, style = name)
        Text(
            move.expected, Modifier.fillMaxWidth().clickable(role = Role.Button) { openPage(move.expected) },
            style = address.copy(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
        )
        Text(stringResource(R.string.link_new), Modifier.padding(top = 12.dp), color = dim, style = name)
        Text(move.address, Modifier.fillMaxWidth(), style = address)
        Text(stringResource(R.string.link_advice), Modifier.padding(top = 16.dp), style = name.trimmed())
    }
    if (asksWhy) MessageDialog(Message(R.string.link_why, stringResource(R.string.more_information)), dismiss = { asksWhy = false }, R.string.close)
}

@Composable
fun BusyDialog(@StringRes message: Int, progress: String?, cancel: (() -> Unit)?) =
    AppDialog(dismiss = null, primary = cancel?.let { R.string.cancel to it }) {
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(32.dp))
            Text(stringResource(message), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (progress != null) Text(progress, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

/** Lets the user pick one of [options]; each has a value and a name. */
@Composable
fun <T> ChoiceDialog(title: String, options: List<Pair<T, String>>, selected: T, dismiss: () -> Unit, choose: (T) -> Unit) =
    AppDialog(dismiss, R.string.cancel to dismiss) {
        Text(title, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge.trimmed())
        for ((value, name) in options) {
            Row(
                Modifier.fillMaxWidth().selectable(value == selected, role = Role.RadioButton) {
                    dismiss()
                    choose(value)
                }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RadioButton(value == selected, onClick = null)
                Text(name, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

/** When day and night start. Each change is valid at once. */
@Composable
fun HoursDialog(hours: Hours, dismiss: () -> Unit, choose: (Hours) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf<Int?>(null) }
    AppDialog(dismiss, R.string.ok to dismiss) {
        Text(stringResource(R.string.day_night), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge.trimmed())
        for ((title, time) in listOf(R.string.day_starts to hours.day, R.string.night_starts to hours.night)) {
            Row(
                Modifier.fillMaxWidth().clickable { choosing = title }.heightIn(min = 56.dp),
                Arrangement.spacedBy(16.dp),
                Alignment.CenterVertically,
            ) {
                Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(timeText(time), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
    when (choosing) {
        R.string.day_starts -> TimeDialog(R.string.day_starts, hours.day, { choosing = null }) { choose(hours.copy(day = it)) }
        R.string.night_starts -> TimeDialog(R.string.night_starts, hours.night, { choosing = null }) { choose(hours.copy(night = it)) }
    }
}

/** One slider for each scene. The wallpaper changes when the finger is lifted. */
@Composable
fun BrightnessDialog(wallpaper: String, brightness: Brightness, hasAod: Boolean, dismiss: () -> Unit, choose: (Brightness) -> Unit) =
    AppDialog(dismiss, R.string.ok to dismiss, R.string.reset to { choose(Brightness()) }) {
        Text(stringResource(R.string.brightness), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge.trimmed())
        Text(wallpaper, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (hasAod) BrightnessSlider(R.string.aod, brightness.aod) { choose(brightness.copy(aod = it)) }
        BrightnessSlider(R.string.lock_screen, brightness.lock) { choose(brightness.copy(lock = it)) }
        BrightnessSlider(R.string.home_screen, brightness.home) { choose(brightness.copy(home = it)) }
    }

@Composable
private fun BrightnessSlider(@StringRes title: Int, percent: Int, choose: (Int) -> Unit) {
    var value by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    val name = stringResource(title)
    val shown = percent(LocalContext.current, value.roundToInt())
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(16.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(shown, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
    }
    // From 20 to 300 in steps of 10: the darkest wallpapers have a third of the light of the brightest ones.
    val spoken = Modifier.semantics {
        contentDescription = name
        stateDescription = shown
    }
    Slider(value, { value = it }, spoken, valueRange = 20f..300f, steps = 27, onValueChangeFinished = { choose(value.roundToInt()) })
}

/** As the language of the app writes it, such as "%50" in Turkish. */
fun percent(context: Context, value: Int): String =
    NumberFormat.getPercentInstance(context.resources.configuration.locales[0]).format(value / 100.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(@StringRes title: Int, time: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    val state = rememberTimePickerState(time / 60, time % 60)
    val confirm = { dismiss(); choose(state.hour * 60 + state.minute) }
    AppDialog(dismiss, R.string.ok to confirm, R.string.cancel to dismiss) {
        Text(stringResource(title), Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.titleLarge.trimmed())
        TimePicker(state, Modifier.fillMaxWidth().wrapContentWidth(), layoutType = TimePickerLayoutType.Vertical)
    }
}

/** Such as "07:00" or "7:00 AM", as the phone shows the time. [minutes] are counted from midnight. */
@Composable
fun timeText(minutes: Int): String =
    DateFormat.getTimeFormat(LocalContext.current).format(GregorianCalendar(2026, Calendar.JANUARY, 1, minutes / 60, minutes % 60).time)

/**
 * A dialog with the same space above and below, which Material's own one does not have. It stays when [dismiss] is null.
 * @param more a third button, on the left of the other two
 */
@Composable
fun AppDialog(
    dismiss: (() -> Unit)?,
    primary: Pair<Int, () -> Unit>? = null,
    secondary: Pair<Int, () -> Unit>? = null,
    more: Pair<Int, () -> Unit>? = null,
    scrolls: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) = Dialog(dismiss ?: {}, DialogProperties(dismissOnBackPress = dismiss != null, dismissOnClickOutside = dismiss != null)) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        // Letters start a little below the top of their line, so a text needs less space there.
        Column(Modifier.padding(24.dp, 20.dp, 24.dp, 24.dp)) {
            Column(Modifier.weight(1f, fill = false).then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier), content = content)
            if (primary == null) return@Column
            if (more == null) {
                Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp)) { Buttons(primary, secondary, Modifier.weight(1f)) }
                return@Column
            }
            FlowRow(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp)) {
                TextButton(more.second, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(0.dp, 8.dp)) { Text(stringResource(more.first)) }
                Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp, Alignment.End)) { Buttons(primary, secondary, padding = PaddingValues(16.dp, 8.dp)) }
            }
        }
    }
}

@Composable
private fun Buttons(
    primary: Pair<Int, () -> Unit>,
    secondary: Pair<Int, () -> Unit>?,
    modifier: Modifier = Modifier,
    padding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    val shape = modifier.heightIn(min = 48.dp)
    if (secondary != null) {
        OutlinedButton(secondary.second, shape, contentPadding = padding) { Text(stringResource(secondary.first), textAlign = TextAlign.Center) }
    }
    Button(primary.second, shape, contentPadding = padding) { Text(stringResource(primary.first), textAlign = TextAlign.Center) }
}

/** Without the extra space of a line above the first and below the last one. */
private fun TextStyle.trimmed() = copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
