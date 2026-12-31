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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the user can do on the main screen. */
interface MainActions {
    fun pickFile()
    fun openDownloadPage(wallpaper: SuperWallpaper)
    fun convert(wallpaper: SuperWallpaper)
    fun apply(wallpaper: SuperWallpaper)
    fun remove(wallpaper: SuperWallpaper)
    fun setPosition(wallpaper: SuperWallpaper, position: Int)
    fun setBrightness(wallpaper: SuperWallpaper, brightness: Brightness)
    fun openSettings()
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (dark) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** @param hasAod whether the wallpapers can be seen on the always-on display */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(items: List<WallpaperItem>, hasAod: Boolean, actions: MainActions, scroll: LazyGridState = rememberLazyGridState()) {
    // A new wallpaper moves to the top of the list, so the list goes there too.
    val installed = items.count { it.status != Status.MISSING }
    var before by remember { mutableIntStateOf(installed) }
    LaunchedEffect(installed) {
        if (installed > before) scroll.animateScrollToItem(0)
        before = installed
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Logo(Modifier.size(36.dp)) { scroll.isScrollInProgress }
                        Text(
                            stringResource(R.string.app_name),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 24.sp),
                        )
                    }
                },
                actions = {
                    IconButton(actions::openSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_about))
                    }
                },
            )
        },
    ) { padding ->
        // One column on phones, more on tablets and in landscape.
        LazyVerticalGrid(
            GridCells.Adaptive(minSize = 340.dp),
            Modifier.fillMaxSize().padding(padding),
            scroll,
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (items.any { it.status == Status.MISSING }) {
                item(key = "choose", span = { GridItemSpan(maxLineSpan) }) {
                    Button(actions::pickFile, Modifier.heightIn(min = 52.dp)) { ButtonLabel(R.drawable.ic_folder, stringResource(R.string.choose_apk)) }
                }
            }
            items(items, key = { it.wallpaper }) { WallpaperCard(it, hasAod, actions) }
        }
    }
}

@Composable
private fun WallpaperCard(item: WallpaperItem, hasAod: Boolean, actions: MainActions) {
    val wallpaper = item.wallpaper
    var choosingBrightness by rememberSaveable { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val shape = Modifier.size(92.dp, 176.dp).clip(RoundedCornerShape(18.dp))
            if (item.status <= Status.ORIGINAL) Image(painterResource(wallpaper.picture), null, shape, contentScale = ContentScale.Crop)
            else Picture(item.picture, shape)
            Column(Modifier.weight(1f)) {
                Text(wallpaper.title, style = MaterialTheme.typography.titleLarge)
                StatusText(item.status)
                if (item.choices.isNotEmpty() && !item.hasStyles && item.status >= Status.READY) Landings(item, actions)
                Spacer(Modifier.height(12.dp))
                val remove = { actions.remove(wallpaper) }
                when (item.status) {
                    Status.MISSING -> OutlinedButton({ actions.openDownloadPage(wallpaper) }, Modifier.fillMaxWidth()) {
                        ButtonLabel(R.drawable.ic_open, stringResource(R.string.find_online))
                    }
                    Status.ORIGINAL -> Actions(R.drawable.ic_convert, R.string.convert, { actions.convert(wallpaper) }, remove)
                    Status.OUTDATED, Status.WITHOUT_AOD, Status.WITH_AOD ->
                        Actions(R.drawable.ic_update, R.string.update, { actions.convert(wallpaper) }, remove)
                    Status.FOREIGN, Status.READY, Status.ACTIVE -> Actions(
                        R.drawable.ic_wallpaper,
                        if (item.status == Status.ACTIVE) R.string.apply_again else R.string.apply,
                        { actions.apply(wallpaper) },
                        remove,
                    ) {
                        if (item.status == Status.FOREIGN) return@Actions
                        OutlinedIconButton({ choosingBrightness = true }, Modifier.size(56.dp, 40.dp), border = ButtonDefaults.outlinedButtonBorder()) {
                            Icon(painterResource(R.drawable.ic_brightness), stringResource(R.string.brightness), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        if (item.hasStyles && item.status >= Status.READY) Styles(item, actions)
    }
    if (choosingBrightness) {
        BrightnessDialog(wallpaper.title, item.brightness, hasAod, { choosingBrightness = false }) { actions.setBrightness(wallpaper, it) }
    }
}

/** Green is done, blue is ready, amber needs something from the user, red is not there. */
@Composable
private fun StatusText(status: Status) {
    val dark = isSystemInDarkTheme()
    val (text, color) = when (status) {
        Status.MISSING -> R.string.status_missing to if (dark) 0xFFFF7B72 else 0xFFD3302F
        Status.ORIGINAL -> R.string.status_original to if (dark) 0xFFFFC453 else 0xFFD98200
        Status.FOREIGN -> R.string.status_foreign to if (dark) 0xFFFFC453 else 0xFFD98200
        Status.OUTDATED -> R.string.status_outdated to if (dark) 0xFFFFC453 else 0xFFD98200
        Status.WITHOUT_AOD -> R.string.status_without_aod to if (dark) 0xFFFFC453 else 0xFFD98200
        Status.WITH_AOD -> R.string.status_with_aod to if (dark) 0xFFFFC453 else 0xFFD98200
        Status.READY -> R.string.status_ready to if (dark) 0xFF6EA8FF else 0xFF1F6FEB
        Status.ACTIVE -> R.string.status_active to if (dark) 0xFF5FD38D else 0xFF1B8A4B
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // As high as a line of the text, so that it stands next to the first one.
        Box(Modifier.size(14.dp, with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }), Alignment.Center) {
            if (status == Status.ACTIVE) Icon(painterResource(R.drawable.ic_check), null, Modifier.requiredSize(16.dp), Color(color))
            else Spacer(Modifier.size(9.dp).background(Color(color), CircleShape))
        }
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The button for the next step, and below it the one to remove the wallpaper. */
@Composable
private fun Actions(@DrawableRes icon: Int, @StringRes name: Int, act: () -> Unit, remove: () -> Unit, more: @Composable () -> Unit = {}) {
    Button(act, Modifier.fillMaxWidth()) { ButtonLabel(icon, stringResource(name)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(remove, Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp)) {
            ButtonLabel(R.drawable.ic_delete, stringResource(R.string.remove))
        }
        more()
    }
}

/** What stands in a button: a picture and, after it, the name. */
@Composable
fun ButtonLabel(@DrawableRes icon: Int, name: String) {
    Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(name, textAlign = TextAlign.Center)
}

/** The places on the planet where the animation can end. */
@Composable
private fun Landings(item: WallpaperItem, actions: MainActions) {
    Text(
        stringResource(R.string.landing),
        Modifier.padding(top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item.choices.forEachIndexed { index, picture ->
            val selected = index == item.position
            val label = stringResource(R.string.landing_number, item.wallpaper.title, index + 1)
            Surface(
                selected = selected,
                onClick = { actions.setPosition(item.wallpaper, index) },
                modifier = Modifier.weight(1f, fill = false).size(38.dp, 54.dp).semantics { contentDescription = label },
                shape = RoundedCornerShape(10.dp),
                border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
            ) { Picture(picture, Modifier.fillMaxSize()) }
        }
    }
}

/** The wallpapers of a package with several. */
@Composable
private fun Styles(item: WallpaperItem, actions: MainActions) {
    // Opens with the chosen one in view.
    LazyRow(
        state = rememberLazyListState(item.position),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(item.choices) { index, picture ->
            val selected = index == item.position
            Column(
                Modifier.width(72.dp).padding(bottom = 8.dp)
                    .selectable(selected, role = Role.RadioButton) { actions.setPosition(item.wallpaper, index) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shape = RoundedCornerShape(14.dp)
                val border = if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
                Picture(picture, Modifier.size(72.dp, 128.dp).clip(shape).then(border))
                Text(
                    item.wallpaper.styles[index].title,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    minLines = 2, // so that the height stays the same while scrolling
                )
            }
        }
    }
}

/** A picture of the wallpaper; dark until it is loaded. */
@Composable
private fun Picture(picture: ImageBitmap?, modifier: Modifier) {
    if (picture != null) Image(picture, null, modifier, contentScale = ContentScale.Crop)
    else Spacer(modifier.background(Color(0xFF0B1020)))
}
