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

import android.app.LocaleManager
import android.content.Context
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * The language of the app. Without a choice it is the one of the phone, or English.
 *
 * From Android 13 on the phone keeps the choice, because its settings have a menu for the language of each app, too.
 */
object AppLanguage {
    /** One per `values-...` folder, and the same as in `xml/locales.xml`. */
    val TAGS = listOf(
        "ar", "az", "bn", "de", "el", "en", "es", "fa", "fr", "he", "hi", "id", "it", "ja", "ko", "mr", "nl", "pl", "pt-BR", "ru", "sv", "ta", "te",
        "th", "tr", "ur", "vi", "zh-CN", "zh-TW",
    )

    /** For these the language alone does not say enough. */
    private val NAMES = mapOf("pt-BR" to "Português (Brasil)", "zh-CN" to "简体中文", "zh-TW" to "繁體中文")

    /** The language's name in that language itself. */
    fun nameOf(tag: String): String =
        NAMES[tag] ?: Locale.forLanguageTag(tag).run { getDisplayLanguage(this).replaceFirstChar { it.titlecase(this) } }

    fun chosen(context: Context): String? {
        if (Build.VERSION.SDK_INT < 33) return preferences(context).getString("language", null)
        val language = context.getSystemService(LocaleManager::class.java).applicationLocales[0] ?: return null
        return TAGS.find { essence(Locale.forLanguageTag(it)) == essence(language) }
    }

    /** Before Android 13 the caller has to start the screen again. */
    fun choose(context: Context, tag: String?) {
        if (Build.VERSION.SDK_INT < 33) return preferences(context).edit { putString("language", tag) }
        context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag.orEmpty())
    }

    /** The phone may name a region or a script, or leave them out. */
    private fun essence(locale: Locale) = ULocale.addLikelySubtags(ULocale.forLocale(locale)).run { language to script }

    private fun preferences(context: Context) = context.getSharedPreferences("app", Context.MODE_PRIVATE)
}
