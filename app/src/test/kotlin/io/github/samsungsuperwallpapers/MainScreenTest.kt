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

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertFalse
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import android.graphics.Bitmap
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.RuntimeEnvironment

/** Draws the real screen in several sizes, and in every language on the smallest one. The pictures are kept in `app/build/screens`. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class MainScreenTest(private val name: String, private val qualifiers: String, private val fontScale: Float) {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : TestWatcher() {
        override fun starting(description: Description) {
            // Keeps the app's update check away from GitHub: nothing listens on this port.
            System.setProperty("https.proxyHost", "127.0.0.1")
            System.setProperty("https.proxyPort", "9")
            RuntimeEnvironment.setQualifiers(qualifiers)
            RuntimeEnvironment.setFontScale(fontScale)
        }
    }).around(compose)

    private val actions = object : MainActions {
        override fun pickFile() = Unit
        override fun openDownloadPage(wallpaper: SuperWallpaper) = Unit
        override fun convert(wallpaper: SuperWallpaper) = Unit
        override fun apply(wallpaper: SuperWallpaper) = Unit
        override fun remove(wallpaper: SuperWallpaper) = Unit
        override fun setPosition(wallpaper: SuperWallpaper, position: Int) = Unit
        override fun setBrightness(wallpaper: SuperWallpaper, brightness: Brightness) {
            assertEquals(SuperWallpaper.SATURN, wallpaper)
            this@MainScreenTest.brightness = brightness
        }

        override fun openSettings() = Unit
    }

    private var night by mutableIntStateOf(WallpaperSettings.NIGHT_AS_DARK_MODE)
    private var hours by mutableStateOf(Hours(7 * 60, 19 * 60))
    private var brightness by mutableStateOf(Brightness())
    private var updateCheck by mutableStateOf(UpdateCheck.NOT_YET)
    private var update by mutableStateOf<Release?>(null)
    private var checksUpdates by mutableStateOf(true)

    private val settingsActions = object : SettingsActions {
        override fun back() = Unit
        override fun open(link: Link) = Unit
        override fun openWebsite() = Unit
        override fun checkUpdates() = Unit
        override fun switchUpdateCheck(on: Boolean) {
            checksUpdates = on
        }

        override fun chooseNight(mode: Int) {
            night = mode
        }

        override fun chooseHours(hours: Hours) {
            this@MainScreenTest.hours = hours
        }

        override fun chooseAnimations(mode: Int) = Unit
        override fun chooseRefreshRate(rate: Int) = Unit
        override fun chooseResolution(width: Int) = Unit
        override fun switchRootAod(on: Boolean) = Unit
        override fun chooseLanguage(tag: String?) = Unit
        override fun reportProblem() = Unit
        override fun openAodSettings() = Unit
    }

    private fun show(content: @Composable () -> Unit) = compose.activity.setContent { AppTheme(content) }

    /** One card per status, so that the longest texts are covered too. */
    private fun show(all: List<Status> = Status.entries - forAod) {
        val items = SuperWallpaper.entries.mapIndexed { index, wallpaper ->
            val status = if (wallpaper == SuperWallpaper.FLYME) Status.READY else all[index % all.size]
            val choices = List(if (wallpaper.styles.size > 1) wallpaper.styles.size else 5) { ImageBitmap(20, 40) }
            WallpaperItem(wallpaper, status, choices = if (status == Status.MISSING) emptyList() else choices)
        }
        show { MainScreen(items, hasAod = true, actions) }
    }

    /** There are more of them than wallpapers. */
    private val forAod = listOf(Status.WITHOUT_AOD, Status.WITH_AOD)

    private fun assertNoTextIsCut() {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
        for (node in texts.fetchSemanticsNodes()) {
            val text = layoutOf(node)
            val widest = (0 until text.lineCount).maxOf { text.getLineRight(it) - text.getLineLeft(it) }
            val fits = widest <= text.size.width + 1 && text.getLineBottom(text.lineCount - 1) <= text.size.height + 1 &&
                (0 until text.lineCount).none(text::isLineEllipsized) && !text.multiParagraph.didExceedMaxLines
            assertTrue("\"${text.layoutInput.text}\" is cut off on $name", fits)
        }
    }

    /** Every button that is in view has a picture before its name, and no word of it is broken. Returns the names. */
    private fun checkButtons(): List<String> {
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val dp = compose.activity.resources.displayMetrics.density
        val isText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
        val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        return compose.onAllNodes(isText and hasAnyAncestor(isButton), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
            val label = node.boundsInRoot
            if (label.height < node.size.height) return@mapNotNull null
            val layout = layoutOf(node)
            val text = layout.layoutInput.text.text
            for (line in 1 until layout.lineCount) {
                assertTrue("\"$text\" is broken on $name", text[layout.getLineStart(line) - 1] in " -" || name.take(2) in listOf("ja", "ko", "th", "zh"))
            }
            // The picture is 18 dp wide and 8 dp away from the name.
            val isRtl = node.layoutInfo.layoutDirection == LayoutDirection.Rtl
            fun colorAt(distance: Float, y: Float) =
                screen.getPixel((if (isRtl) label.right + distance else label.left - distance).roundToInt(), (label.center.y + y).roundToInt())
            val background = colorAt(4 * dp, 0f)
            val drawn = (8..26).sumOf { x -> (-9..9).count { y -> colorAt(x * dp, y * dp) != background } }
            assertTrue("\"$text\" has no picture on $name", drawn > 15) // the thin check mark has the least
            text
        }
    }

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!(results))
        return results.single()
    }

    private fun save(part: String, node: SemanticsNodeInteraction = compose.onRoot()) {
        val file = File("build/screens/$name-$part.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `every text fits`() {
        show()
        val list = compose.onAllNodes(hasScrollToIndexAction())[0]
        val buttons = mutableSetOf<String>()
        for (index in SuperWallpaper.entries.indices) {
            list.performScrollToIndex(index)
            assertNoTextIsCut()
            buttons += checkButtons()
            if (index % 3 == 0) save("list$index")
        }
        val names = listOf(R.string.choose_apk, R.string.find_online, R.string.convert, R.string.update, R.string.apply, R.string.apply_again, R.string.remove)
        assertEquals(names.map(compose.activity::getString).toSet(), buttons)
        val styles = compose.onAllNodes(hasScrollToIndexAction())[1]
        for (index in SuperWallpaper.FLYME.styles.indices step 3) {
            styles.performScrollToIndex(index)
            assertNoTextIsCut()
        }
        show(forAod)
        for (index in forAod.indices) {
            compose.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(index)
            assertNoTextIsCut()
        }
        save("aod")
    }

    /** The stars once changed with every frame, so that the app never came to rest. */
    @Test fun `the stars twinkle in steps and not while the user scrolls`() {
        var isBusy = false
        show { Logo(Modifier.size(64.dp).testTag("logo")) { isBusy } }
        fun after(milliseconds: Long): Bitmap {
            compose.mainClock.advanceTimeBy(milliseconds)
            return compose.onNodeWithTag("logo").captureToImage().asAndroidBitmap()
        }
        val start = after(0)
        assertTrue(after(90).sameAs(start))
        assertFalse(after(600).sameAs(start))
        isBusy = true
        val stopped = after(0)
        assertTrue(after(600).sameAs(stopped))
    }

    /** As in the owner's file: at first only the dot, then light that flows up the Y. */
    @Test fun `the site's logo moves in steps and not while the user scrolls`() {
        var isBusy = false
        show { SiteLogo(Modifier.size(64.dp).testTag("site")) { isBusy } }
        fun after(milliseconds: Long): Bitmap {
            compose.mainClock.advanceTimeBy(milliseconds)
            return compose.onNodeWithTag("site").captureToImage().asAndroidBitmap()
        }
        fun Bitmap.at(x: Int, y: Int) = getPixel(x * width / 64, y * height / 64)
        val white = Color(0xFFF4F6FB).toArgb()
        val start = after(0)
        assertEquals(white, start.at(32, 44))
        assertTrue(after(40).sameAs(start))
        val flowing = after(500)
        assertNotEquals(white, flowing.at(32, 44))
        assertEquals(white, flowing.at(19, 17)) // the light is not at the top yet
        assertEquals(white, after(500).at(32, 44)) // and here it has left the foot
        isBusy = true
        val stopped = after(0)
        assertTrue(after(600).sameAs(stopped))
    }

    @Test fun `the title is one line`() {
        show()
        val title = compose.onNodeWithText("Super Wallpapers for Samsung", useUnmergedTree = true)
        assertEquals(1, layoutOf(title.fetchSemanticsNode()).lineCount)
    }

    @Test fun `the settings fit and their choices can be changed`() {
        val context = compose.activity
        showSettings(Limit(60, 120, listOf(60, 30)), Limit(0, 1440, listOf(1080, 720)))
        // The owner's projects first, then this one, the profile, the licences, and below them the copyright, which opens nothing.
        val rows = listOf(context.getString(R.string.my_projects), "Super Wallpapers for Samsung", "Hüseyin [YMK]") +
            listOf(R.string.license, R.string.third_party_notices).map(context::getString)
        val copyright = listOf("Copyright © 2026 Hüseyin Yamakoğlu", context.getString(R.string.license_notice))
        val nodes = rows.map { hasText(it) and hasClickAction() } + copyright.map { hasText(it) and !hasClickAction() }
        val tops = nodes.map { compose.onNode(it).fetchSemanticsNode().positionInRoot.y } // also of those below the screen
        assertEquals(tops.sorted(), tops)
        assertNoTextIsCut()
        save("settings")
        compose.onNodeWithText(context.getString(R.string.aod_settings)).performScrollTo()
        assertTrue(context.getString(R.string.aod_settings) in checkButtons())
        save("settings-end")

        compose.onNodeWithText(context.getString(R.string.day_night)).performScrollTo().performClick()
        checkDialog("night")
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        compose.onNodeWithText("60 Hz").performScrollTo()
        compose.onNodeWithText(context.getString(R.string.resolution)).performScrollTo().performClick()
        compose.onAllNodesWithText("${context.getString(R.string.same_as_phone)} (WQHD+)").assertCountEquals(2) // and behind it
        compose.onNodeWithText("FHD+").assertExists()
        compose.onNodeWithText("HD+").assertExists()
        assertNoTextIsCut()
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.language)).performScrollTo().performClick()
        compose.onNodeWithText("Tiếng Việt").assertExists()
        save("languages", compose.onNode(isDialog()))
    }

    @Test fun `day and night can follow the clock`() {
        val context = compose.activity
        showSettings(Limit(0, 60, listOf(30)), Limit(0, 1080, listOf(720)))
        compose.onNodeWithText(context.getString(R.string.day_night)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.night_clock)).performScrollTo().performClick()
        checkDialog("hours")
        assertEquals(WallpaperSettings.NIGHT_BY_CLOCK, night)
        compose.onNodeWithText(context.getString(R.string.night_starts)).performClick()
        save("time", compose.onAllNodes(isDialog())[1])
        compose.onAllNodesWithText(context.getString(R.string.ok)).onLast().performClick()
        assertEquals(Hours(7 * 60, 19 * 60), hours)
        compose.onNodeWithText(context.getString(R.string.ok)).performClick()
        assertNoTextIsCut() // with the hours in the list
    }

    @Test fun `every wallpaper has its own brightness for each scene`() {
        val context = compose.activity
        show { MainScreen(listOf(WallpaperItem(SuperWallpaper.SATURN, Status.READY, brightness = brightness)), hasAod = true, actions) }
        compose.onNodeWithContentDescription(context.getString(R.string.brightness)).performClick()
        checkDialog("brightness")
        compose.onNodeWithContentDescription(context.getString(R.string.aod)).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        assertEquals(Brightness(aod = 150), brightness)
        // A screen reader once said "150.0".
        compose.onNodeWithContentDescription(context.getString(R.string.aod)).assert(hasStateDescription(percent(context, 150)))
        compose.onNodeWithContentDescription(context.getString(R.string.home_screen)).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        assertEquals(Brightness(aod = 150, home = 20), brightness)
        assertNoTextIsCut()
        compose.onNodeWithText(context.getString(R.string.reset)).performClick()
        assertEquals(Brightness(), brightness)
    }

    @Test fun `the button for updates tells the result`() {
        val context = compose.activity
        showSettings(Limit(0, 60, listOf(30)), Limit(0, 1080, listOf(720)))
        fun check(state: UpdateCheck, text: String) {
            updateCheck = state
            compose.onNodeWithText(text).performScrollTo()
            assertTrue(text in checkButtons())
            assertNoTextIsCut()
        }
        check(UpdateCheck.NOT_YET, context.getString(R.string.check_updates))
        check(UpdateCheck.DONE, context.getString(R.string.up_to_date))
        check(UpdateCheck.FAILED, context.getString(R.string.check_failed))
        updateCheck = UpdateCheck.RUNNING
        compose.onNodeWithContentDescription(context.getString(R.string.checking)).assertExists()
        update = Release("1.0.1", "", "")
        check(UpdateCheck.DONE, context.getString(R.string.update_available, "1.0.1"))
    }

    @Test fun `the check at the start can be switched off`() {
        showSettings(Limit(0, 60, listOf(30)), Limit(0, 1080, listOf(720)))
        val switch = compose.onNodeWithText(compose.activity.getString(R.string.check_at_start)).performScrollTo()
        switch.assertIsOn().performClick().assertIsOff()
        assertFalse(checksUpdates)
        assertNoTextIsCut()
        save("update-check-off")
    }

    @Test fun `a new wallpaper brings the list to the top`() {
        var items by mutableStateOf(SuperWallpaper.entries.map { WallpaperItem(it, Status.MISSING) })
        show { MainScreen(items, hasAod = true, actions) }
        val choose = compose.activity.getString(R.string.choose_apk)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        items = listOf(WallpaperItem(SuperWallpaper.FLYME, Status.READY)) + items.dropLast(1)
        compose.onNodeWithText(choose).assertIsDisplayed()
        compose.onNodeWithText("Flyme").assertIsDisplayed()

        items = items.map { it.copy(status = Status.READY) }
        compose.onNodeWithText(choose).assertDoesNotExist()
    }

    @Test fun `the licences are part of the app`() {
        for (file in listOf("LICENSE", "THIRD-PARTY-NOTICES.md", "licenses/Apache-2.0.txt").map { File("../$it") }) {
            assertEquals(file.name, file.readText(), compose.activity.assets.open(file.name).bufferedReader().use { it.readText() })
        }
    }

    /** They were once only a link to gnu.org, which does not always answer. */
    @Test fun `the licences can be read in the app`() {
        showSettings(Limit(0, 60, listOf(30)), Limit(0, 1080, listOf(720)))
        val apache = "Apache License Version 2.0, January 2004 http://www.apache.org/licenses/"
        compose.onNodeWithText(compose.activity.getString(R.string.license)).performClick()
        val title = compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE Version 3, 29 June 2007").assertIsDisplayed()
        assertEquals(ResolvedTextDirection.Ltr, layoutOf(title.fetchSemanticsNode()).getParagraphDirection(0))
        // Short lines once stood on the right in Arabic.
        assertEquals(title.fetchSemanticsNode().boundsInRoot.left, compose.onNodeWithText("Preamble").fetchSemanticsNode().boundsInRoot.left)
        save("licence", compose.onNode(isDialog()))
        // Only the licence of the app itself, which ends with this line.
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("https://www.gnu.org/licenses/why-not-lgpl.html", substring = true))
        assertThrows(AssertionError::class.java) { list.performScrollToNode(hasText(apache)) }
        compose.onNodeWithText(compose.activity.getString(R.string.close)).performClick()
        compose.onNode(isDialog()).assertDoesNotExist()

        compose.onNodeWithText(compose.activity.getString(R.string.third_party_notices)).performClick()
        compose.onNodeWithText("Third-party notices").assertIsDisplayed()
        save("notices", compose.onNode(isDialog()))
        // In the order of the text, and without the signs of Markdown.
        for (part in listOf("Icons", "MIT License", apache)) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(part))
            assertNoTextIsCut()
        }
        compose.onNodeWithText(compose.activity.getString(R.string.close)).performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test fun `limits without a choice are not shown`() {
        showSettings(Limit(0, 60, emptyList()), Limit(1080, 720, emptyList()))
        compose.onNodeWithText(compose.activity.getString(R.string.refresh_rate)).assertDoesNotExist()
        compose.onNodeWithText("FHD+").performScrollTo() // chosen earlier, at a higher resolution of the phone
    }

    private fun showSettings(refreshRate: Limit, resolution: Limit) = show {
        SettingsScreen(
            "1.0.0", updateCheck, update, checksUpdates, true, rootAod = true, night, hours, WallpaperSettings.ANIMATIONS_AS_ANDROID,
            refreshRate, resolution, language = null, settingsActions,
        )
    }

    @Test fun `the message dialogs are balanced`() {
        show { MessageDialog(Message(R.string.error_no_app), {}) }
        checkDialog("message")
        show { MessageDialog(Message(R.string.error_not_original, "com.miui.miwallpaper.snowmountain.apk"), {}) }
        checkDialog("long-message")
    }

    @Test fun `the dialogs for the always-on display with root are balanced`() {
        show { RootAodDialog({}, {}) }
        checkDialog("root-aod")
        for (needsUpdate in listOf(true, false)) {
            show { RestartDialog(needsUpdate, {}, {}) }
            checkDialog("restart-$needsUpdate")
            // From One UI 6.1 on there is no "Update" to tap, but the dialog once asked for it.
            compose.onAllNodesWithText(compose.activity.getString(R.string.restart_update)).assertCountEquals(if (needsUpdate) 1 else 0)
        }
        show { MessageDialog(Message(R.string.error_no_vector), {}, R.string.get_vector) }
        checkDialog("no-vector")
        for (text in listOf(R.string.error_no_root, R.string.error_no_root_off)) {
            show { MessageDialog(Message(text), {}) }
            checkDialog("no-root")
        }
    }

    @Test fun `the progress dialog is balanced`() {
        show { BusyDialog(R.string.converting, progress = "2/6", cancel = null) }
        checkDialog("busy")
    }

    @Test fun `the update dialog tells what is new`() {
        val notes = "<h3>New</h3>\n<ul>\n<li>The home screen scene plays after unlocking.</li>\n<li>English names.</li>\n</ul>"
        show { UpdateDialog(Release("0.4.0", notes, "https://example.org/app.apk"), {}, {}) }
        // They are English in every language. In Arabic the bullets once lay on the first words.
        val layout = layoutOf(compose.onNodeWithText("The home screen scene plays after unlocking.", substring = true).fetchSemanticsNode())
        for (line in 0 until layout.lineCount) assertEquals(ResolvedTextDirection.Ltr, layout.getParagraphDirection(layout.getLineStart(line)))
        for (button in listOf(R.string.install, R.string.close)) compose.onNodeWithText(compose.activity.getString(button)).assertExists()
        checkDialog("update")
    }

    @Test fun `the question about a new address shows both, and only the expected one can be opened`() {
        val context = compose.activity
        val known = Link.REPORT.address
        val new = "https://codeberg.org/somebody-with-a-long-name/super-wallpapers-for-samsung/issues/new?template=bug_report.yml"
        val opened = mutableListOf<String>()
        val answers = mutableListOf<Boolean>()
        show { LinkDialog(Move(known, new) { answers += it }) { opened += it } }
        for (address in listOf(known, new)) {
            val layout = layoutOf(compose.onNodeWithText(address).performClick().fetchSemanticsNode())
            assertEquals(ResolvedTextDirection.Ltr, layout.getParagraphDirection(0))
        }
        assertEquals(listOf(known), opened)
        checkDialog("link")
        val (more, cancel, confirm) = listOf(R.string.more_information, R.string.cancel, R.string.confirm).map {
            compose.onNode(hasText(context.getString(it)) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val isRightToLeft = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        assertTrue(if (isRightToLeft) confirm.right < cancel.left && cancel.left < more.right else more.left < cancel.right && cancel.right < confirm.left)
        assertEquals(cancel.center.y, confirm.center.y, 1f)

        compose.onNodeWithText(context.getString(R.string.more_information)).performClick()
        compose.onNodeWithText("Hüseyin Yamakoğlu", substring = true).assertExists()
        assertNoTextIsCut()
        save("link-why", compose.onAllNodes(isDialog())[1])
        compose.onNodeWithText(context.getString(R.string.close)).performClick()
        assertEquals(emptyList<Boolean>(), answers)
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        compose.onNodeWithText(context.getString(R.string.confirm)).performClick()
        assertEquals(listOf(false, true), answers)
    }

    @Test fun `the changes of many versions can be scrolled, and the buttons stay`() {
        val notes = (20 downTo 2).joinToString("") { "<h3>1.0.$it</h3>\n<ul>\n<li>The first change of 1.0.$it.</li>\n<li>The second one.</li>\n</ul>" }
        show { UpdateDialog(Release("1.0.20", notes, "https://example.org/app.apk"), {}, {}) }
        compose.onNodeWithText("The first change of 1.0.2.", substring = true).assertExists()
        for (button in listOf(R.string.install, R.string.close)) compose.onNodeWithText(compose.activity.getString(button)).assertIsDisplayed()
        save("updates", compose.onNode(isDialog()))
    }

    /** Nothing is cut off, and the space above the content is as high as the one below it. */
    private fun checkDialog(part: String) {
        assertNoTextIsCut()
        val dialog = compose.onNode(isDialog())
        save(part, dialog)
        val picture = dialog.captureToImage().asAndroidBitmap()
        val background = picture.getPixel(picture.width / 2, 2)
        val density = compose.activity.resources.displayMetrics.density
        val corner = (28 * density).roundToInt()
        val content = (0 until picture.height).filter { y ->
            (corner until picture.width - corner).any { x -> picture.getPixel(x, y) != background }
        }
        val above = content.first() / density
        val below = (picture.height - 1 - content.last()) / density
        assertTrue("$part on $name: $above dp above, $below dp below", abs(above - below) < 7)
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun screens() = listOf(
            arrayOf<Any>("4in", "en-rUS-w320dp-h569dp-xhdpi", 1f),
            arrayOf<Any>("5in", "en-rUS-w360dp-h640dp-xhdpi", 1f),
            arrayOf<Any>("5in-largefont", "en-rUS-w360dp-h640dp-xhdpi", 1.3f),
            arrayOf<Any>("s10", "en-rUS-w411dp-h828dp-night-420dpi", 1.1f),
            arrayOf<Any>("s26ultra", "en-rUS-w384dp-h832dp-night-600dpi", 1f),
            arrayOf<Any>("landscape", "en-rUS-w740dp-h360dp-land-xxhdpi", 1f),
            arrayOf<Any>("tablet", "en-rUS-w800dp-h1280dp-xhdpi", 1f),
        ) + (AppLanguage.TAGS - "en").map { arrayOf<Any>(it, it.replace("-", "-r") + "-w320dp-h569dp-xhdpi", 1f) }
    }
}
