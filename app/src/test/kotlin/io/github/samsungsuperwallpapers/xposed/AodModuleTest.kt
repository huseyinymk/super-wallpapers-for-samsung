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

package io.github.samsungsuperwallpapers.xposed

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import com.android.tools.r8.origin.Origin
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.HookBuilder
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedInterface.Invoker
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.Hashtable
import kotlin.reflect.KClass

/** Runs the module on stand-ins for the places in One UI that it changes, as they are in the firmware of 4.1 to 8. */
@RunWith(RobolectricTestRunner::class)
class AodModuleTest {
    @get:Rule val folder = TemporaryFolder()

    private val ours = "io.github.huseyinymk.superwallpapers.saturn"

    @Test fun `our wallpapers may use Android's way before One UI 6_1`() = with(Phone(ONE_UI_6)) {
        startSystem()
        assertEquals(GRANTED, call(Permissions(), "checkPermission", AodModule.AMBIENT_WALLPAPER, ours, 0))
        assertEquals("another order", GRANTED, call(Permissions(), "checkPermission", ours, AodModule.AMBIENT_WALLPAPER, 0))
        assertEquals(DENIED, call(Permissions(), "checkPermission", AodModule.AMBIENT_WALLPAPER, "com.example", 0))
        assertEquals(DENIED, call(Permissions(), "checkPermission", "android.permission.CAMERA", ours, 0))
        assertEquals(DENIED, call(Permissions(), "checkPermission", AodModule.SAMSUNGS_WAY, ours, 0))
        assertEquals("Samsung's switch", "0", Features.table[FULL_SCREEN])
    }

    @Test fun `Samsung's way is switched on from One UI 6_1 on`() {
        for ((version, permissions) in listOf(ONE_UI_6_1 to Permissions(), ONE_UI_7 to NewPermissions())) with(Phone(version, permissions::class)) {
            startSystem()
            assertEquals("1", Features.table[FULL_SCREEN])
            assertEquals("0", Features.table["SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_REFRESH_RATE"])
            assertEquals("the copy in 6.1", true, CoreRune.FW_INFINITY_WALLPAPER_IN_AOD)

            // The app has to see that the module works, but the wallpapers must not go Android's way too.
            fun ask(permission: String) =
                if (permissions is Permissions) call(permissions, "checkPermission", permission, ours, 0)
                else call(permissions, "checkPermission", ours, permission, "default:0", 0)
            assertEquals(GRANTED, ask(AodModule.SAMSUNGS_WAY))
            assertEquals(DENIED, ask(AodModule.AMBIENT_WALLPAPER))
        }
    }

    @Test fun `a phone that can do it by itself stays as it is`() = with(Phone(ONE_UI_7, NewPermissions::class)) {
        Features.table[FULL_SCREEN] = "1"
        startSystem()
        startSystemUi()
        assertEquals(emptySet<Executable>(), hooks.keys)
        assertEquals("1", Features.table["SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_REFRESH_RATE"])
        assertEquals(-1, DeviceType.supportLightReveal)
    }

    @Test fun `a phone of another maker stays as it is`() = with(Phone(null)) {
        startSystem()
        startSystemUi()
        assertEquals(emptySet<Executable>(), hooks.keys)
    }

    @Test fun `the AOD has light on phones without a table for it`() = with(Phone(ONE_UI_7)) {
        startSystemUi()
        assertEquals("1", Features.table[FULL_SCREEN])
        assertEquals("no black layer without a known power button", 1, DeviceType.supportLightReveal)

        call(null, "createSpline", null, null, type = Spline::class.java)
        assertEquals(Spline.lux!!.size, Spline.nits!!.size)
        assertEquals("rising, as the curve needs it", Spline.nits!!.sorted(), Spline.nits!!.toList())
        assertEquals("rising, as the curve needs it", Spline.lux!!.sorted(), Spline.lux!!.toList())

        call(null, "createSpline", floatArrayOf(1f, 2f), floatArrayOf(3f, 4f), type = Spline::class.java)
        assertArrayEquals("the phone has its own", floatArrayOf(1f, 2f), Spline.lux, 0f)
        assertArrayEquals("the phone has its own", floatArrayOf(3f, 4f), Spline.nits, 0f)
    }

    @Test fun `the window keeps our wallpaper on the AOD`() {
        for (manager in listOf(OldManager(), NewManager())) with(Phone(ONE_UI_6, manager::class)) {
            startSystemUi()
            repeat(2) { if (manager is OldManager) call(manager, "setAODPlugin", null, AodApp()) else call(manager, "setAODPlugin", AodApp()) }
            fun showsWallpaper(dozing: Boolean): Boolean {
                val layout = WindowManager.LayoutParams().apply { flags = WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER }
                call(AodApp(), "applyAODFlags", layout, dozing, false)
                return layout.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER != 0
            }
            assertEquals("another wallpaper", false, showsWallpaper(dozing = true))
            ScrimState.AOD.mWallpaperSupportsAmbientMode = true
            assertEquals(true, showsWallpaper(dozing = true))
            assertEquals("not the AOD", false, showsWallpaper(dozing = false))
        }
    }

    /** Samsung lights only the clock otherwise. */
    @Test fun `the whole panel is lit behind our wallpaper, and behind every one with Samsung's way`() {
        installAodApp()
        fun isWholePanelLit(phone: Phone, isOurs: Boolean): Boolean = with(phone) {
            Reasons.why = 2 // one of Samsung's own reasons
            startSystemUi()
            call(OldManager(), "setAODPlugin", null, AodApp())
            ScrimState.AOD.mWallpaperSupportsAmbientMode = isOurs
            call(AodApp(), "applyAODFlags", WindowManager.LayoutParams(), true, false)
            assertEquals("Samsung's own reason stays", 2, Reasons.why and 3)
            Reasons.why != 2
        }
        assertEquals(true, isWholePanelLit(Phone(ONE_UI_6), isOurs = true))
        assertEquals(false, isWholePanelLit(Phone(ONE_UI_6), isOurs = false))
        assertEquals(true, isWholePanelLit(Phone(ONE_UI_7), isOurs = false))
    }

    private fun installAodApp() {
        val name = Reasons::class.java.name.replace('.', '/') + ".class"
        val code = javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }
        val apk = folder.root.resolve("aod.zip")
        D8.run(
            D8Command.builder().addClassProgramData(code, Origin.unknown()).setMinApiLevel(30).setDisableDesugaring(true)
                .setOutput(apk.toPath(), OutputMode.DexIndexed).build(),
        )
        val packages = shadowOf(getApplicationContext<Context>().packageManager)
        packages.installPackage(PackageInfo().apply {
            packageName = "com.samsung.android.app.aodservice"
            applicationInfo = ApplicationInfo().also { it.packageName = packageName }
        })
        packages.getInternalMutablePackageInfo("com.samsung.android.app.aodservice").applicationInfo!!.sourceDir = apk.path
    }

    @Test fun `our wallpaper has no time limit and is reached from every screen`() = with(Phone(ONE_UI_6)) {
        startSystemUi()
        fun isHidden() = ScrimController().also { call(it, "onHideWallpaperTimeout") }.isHidden
        fun isSmooth(alwaysOn: Boolean) = DozeParameters(alwaysOn).also { call(it, "setControlScreenOffAnimation", false) }.isSmooth
        assertEquals(true, isHidden())
        assertEquals(false, isSmooth(alwaysOn = true))
        ScrimState.AOD.mWallpaperSupportsAmbientMode = true
        assertEquals(false, isHidden())
        assertEquals(true, isSmooth(alwaysOn = true))
        assertEquals("the AOD is off", false, isSmooth(alwaysOn = false))
    }

    /**
     * On the way to low power it is dark for a moment. Seen on a Galaxy S10 with One UI 4.1: the blink came whenever the panel
     * changed. In low power it also shows only 30 pictures per second, and the animation stuttered.
     */
    @Test fun `the panel goes to low power when nobody looks at it any more`() = with(Phone(ONE_UI_6)) {
        startSystemUi()
        val screen = DozeScreenState()
        fun change(state: Int) = call(screen, "applyScreenState", state, false)
        fun wait(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        change(Display.STATE_ON)
        change(Display.STATE_DOZE_SUSPEND)
        assertEquals("another wallpaper", Display.STATE_DOZE_SUSPEND, screen.state)

        ScrimState.AOD.mWallpaperSupportsAmbientMode = true
        for (request in listOf(0L, 6L)) { // when One UI asks for it: locked from the home screen, and from the lock screen
            change(Display.STATE_ON)
            wait(request)
            change(Display.STATE_DOZE_SUSPEND)
            wait(9 - request)
            assertEquals("asked after $request s, 9 s after the lock", Display.STATE_ON, screen.state)
            wait(2)
            assertEquals("asked after $request s, 11 s after the lock", Display.STATE_DOZE_SUSPEND, screen.state)
        }

        for (awake in listOf(Display.STATE_ON, Display.STATE_UNKNOWN)) { // the second one ends the Always On Display
            change(Display.STATE_ON)
            change(Display.STATE_DOZE_SUSPEND)
            wait(2)
            change(awake)
            wait(20)
            assertEquals("somebody woke the phone", awake, screen.state)
        }
    }

    /** It would stay black until then. */
    @Test fun `a panel that is off does not wait`() = with(Phone(ONE_UI_6)) {
        startSystemUi()
        ScrimState.AOD.mWallpaperSupportsAmbientMode = true
        val screen = DozeScreenState()
        for (state in listOf(Display.STATE_ON, Display.STATE_OFF, Display.STATE_DOZE_SUSPEND)) call(screen, "applyScreenState", state, false)
        assertEquals(Display.STATE_DOZE_SUSPEND, screen.state)
    }

    @Test fun `Samsung's way keeps its own times for the panel`() {
        for (version in listOf(ONE_UI_6_1, ONE_UI_7)) with(Phone(version)) {
            startSystemUi()
            val screen = DozeScreenState()
            call(screen, "applyScreenState", Display.STATE_ON, false)
            call(screen, "applyScreenState", Display.STATE_DOZE_SUSPEND, false)
            assertEquals(Display.STATE_DOZE_SUSPEND, screen.state)
        }
    }

    /** Android compiles a method into its callers, where Vector does not see it. One UI 6.0 left out the method between two of them. */
    @Test fun `the panel's state is seen wherever it is changed`() = with(Phone(ONE_UI_6)) {
        startSystemUi()
        assertEquals(setOf("transitionTo", "run"), interpreted.map { it.name }.toSet())
    }

    @Test fun `the panel is still changed where one of the callers is missing`() = with(Phone(ONE_UI_6)) {
        missing = "com.android.systemui.doze.DozeScreenState\$\$ExternalSyntheticLambda0"
        startSystemUi()
        assertTrue("applyScreenState" in hooks.keys.map { it.name })
    }

    @Test fun `a missing place does not keep the others from being changed`() = with(Phone(ONE_UI_6)) {
        missing = "com.android.systemui.statusbar.phone.DozeParameters" // Android reports a missing class of a class as an Error
        startSystemUi()
        assertEquals(setOf("onHideWallpaperTimeout", "applyScreenState", "setAODPlugin"), hooks.keys.map { it.name }.toSet())
    }

    /** System UI reads the switches of the phone when these classes start, and too early it gets wrong answers. */
    @Test fun `no class of System UI is started too early`() = with(Phone(ONE_UI_6, Early::class)) {
        startSystemUi()
        assertFalse(isEarlyStarted)
    }

    /** A phone with a certain One UI (or another maker's), and Vector on it. */
    private class Phone(version: Int?, vararg others: KClass<*>) : ClassLoader(AodModuleTest::class.java.classLoader) {
        private val classes = buildMap {
            if (version != null) put("android.os.Build\$VERSION", Version::class)
            put("android.util.Spline", Spline::class)
            put("com.samsung.android.feature.SemFloatingFeature", Features::class)
            put("com.samsung.android.rune.CoreRune", CoreRune::class)
            put("com.android.server.pm.permission.PermissionManagerService", others.find { "Permissions" in it.simpleName!! } ?: Permissions::class)
            put("com.android.systemui.doze.PluginAODManager", others.find { "Manager" in it.simpleName!! } ?: OldManager::class)
            put("com.android.systemui.doze.DozeScreenState", DozeScreenState::class)
            put("com.android.systemui.doze.DozeScreenState\$\$ExternalSyntheticLambda0", PendingState::class)
            put("com.android.systemui.statusbar.phone.DozeParameters", DozeParameters::class)
            put("com.android.systemui.statusbar.phone.ScrimController", ScrimController::class)
            put("com.android.systemui.statusbar.phone.ScrimState", others.find { it == Early::class } ?: ScrimState::class)
            put("com.android.systemui.util.DeviceType", DeviceType::class)
        }
        val hooks = mutableMapOf<Executable, Hooker>()
        val interpreted = mutableListOf<Executable>()
        var missing = ""
        private val module = AodModule()

        init {
            Version.SEM_PLATFORM_INT = version ?: 0
            Features.table.clear()
            Features.table[FULL_SCREEN] = "0"
            Features.table["SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_REFRESH_RATE"] = "1"
            CoreRune.FW_INFINITY_WALLPAPER_IN_AOD = false
            DeviceType.supportLightReveal = -1
            ScrimState.AOD.mWallpaperSupportsAmbientMode = false
            module.attachFramework(
                proxy<XposedInterface> { name, args ->
                    when (name) {
                        "hook" -> proxy<HookBuilder> { _, hook ->
                            assertNull("hooked twice", hooks.put(args[0] as Executable, hook[0] as Hooker))
                            null
                        }
                        "getInvoker" -> proxy<Invoker<*, *>> { _, call -> call(call[0], args[0] as Method, call[1] as Array<*>) }
                        "deoptimize" -> interpreted.add(args[0] as Executable)
                        else -> null
                    }
                },
            ) {}
        }

        override fun loadClass(name: String, resolve: Boolean): Class<*> = when {
            name == missing -> throw NoClassDefFoundError(name)
            name in classes -> classes.getValue(name).java
            name == "android.os.Build\$VERSION" -> Any::class.java // without Samsung's number
            else -> super.loadClass(name, resolve)
        }

        fun startSystem() = module.onSystemServerStarting(proxy<SystemServerStartingParam> { _, _ -> this })

        fun startSystemUi() {
            repeat(2) { // the second time for the AOD app
                module.onPackageReady(proxy<PackageReadyParam> { name, _ -> if (name == "getPackageName") "com.android.systemui" else this })
            }
        }

        /** Calls a method the way Android does with Vector. */
        fun call(target: Any?, name: String, vararg args: Any?, type: Class<*> = target!!.javaClass) =
            call(target, type.declaredMethods.single { it.name == name }, args)

        private fun call(target: Any?, method: Method, args: Array<out Any?>): Any? {
            val hook = hooks[method] ?: return method.invoke(target, *args)
            return hook.intercept(
                proxy<Chain> { name, given ->
                    when (name) {
                        "getThisObject" -> target
                        "getArgs" -> args.toList()
                        "getArg" -> args[given[0] as Int]
                        else -> method.invoke(target, *(given.firstOrNull() as Array<*>? ?: args))
                    }
                },
            )
        }

        private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args -> answer(method.name, args ?: emptyArray()) } as T
    }

    object Version { @JvmField var SEM_PLATFORM_INT = 0 }

    class Features(@JvmField val mFeatureList: Hashtable<String, String>) {
        companion object {
            val table = Hashtable<String, String>()
            @JvmStatic fun getInstance() = Features(table)
        }
    }

    object CoreRune { @JvmField var FW_INFINITY_WALLPAPER_IN_AOD = false }

    object DeviceType { @JvmField var supportLightReveal = -1 }

    object Spline {
        var lux: FloatArray? = null
        var nits: FloatArray? = null

        @JvmStatic fun createSpline(x: FloatArray?, y: FloatArray?) {
            lux = x
            nits = y
        }
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    class Permissions { fun checkPermission(a: String, b: String, user: Int) = DENIED }

    @Suppress("unused", "UNUSED_PARAMETER")
    class NewPermissions { fun checkPermission(name: String, permission: String, device: String, user: Int) = DENIED }

    @Suppress("unused", "UNUSED_PARAMETER")
    class OldManager { fun setAODPlugin(context: Context?, plugin: AodApp?) {} }

    @Suppress("unused", "UNUSED_PARAMETER")
    class NewManager { fun setAODPlugin(plugin: AodApp?) {} }

    @Suppress("unused", "UNUSED_PARAMETER")
    class AodApp {
        fun applyAODFlags(layout: WindowManager.LayoutParams, dozing: Boolean, isCovered: Boolean) {
            layout.flags = layout.flags and WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER.inv()
        }
    }

    object Reasons {
        @JvmField var why = 0
        @JvmField var clock = Rect()
        @JvmField var charging = Rect()
    }

    class ScrimState {
        @JvmField var mWallpaperSupportsAmbientMode = false

        companion object {
            @JvmField val AOD = ScrimState()
        }
    }

    /** Leaves a note when it is started. */
    class Early {
        @JvmField var mWallpaperSupportsAmbientMode = false

        companion object {
            @JvmField val AOD = Early().also { isEarlyStarted = true }
        }
    }

    class ScrimController {
        var isHidden = false

        fun onHideWallpaperTimeout() {
            isHidden = true
        }
    }

    class DozeParameters(private val alwaysOn: Boolean) {
        var isSmooth = false

        fun getAlwaysOn() = alwaysOn

        fun setControlScreenOffAnimation(on: Boolean) {
            isSmooth = on
        }
    }

    @Suppress("UNUSED_PARAMETER")
    class DozeScreenState {
        var state = Display.STATE_UNKNOWN

        fun applyScreenState(state: Int, isDelayed: Boolean) {
            this.state = state
        }

        fun transitionTo(old: Any, new: Any) = Unit
    }

    class PendingState : Runnable {
        override fun run() = Unit
    }

    private companion object {
        const val GRANTED = PackageManager.PERMISSION_GRANTED
        const val DENIED = PackageManager.PERMISSION_DENIED
        const val FULL_SCREEN = "SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_FULLSCREEN"
        var isEarlyStarted = false
        const val ONE_UI_6 = 150_000
        const val ONE_UI_6_1 = 150_100
        const val ONE_UI_7 = 160_000
    }
}
