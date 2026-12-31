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
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.WindowManager
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam
import io.github.samsungsuperwallpapers.converter.DexReader
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.zip.ZipFile

/**
 * Shows our wallpapers on the Always On Display of rooted phones whose One UI does not do that by itself. Other phones
 * stay as they are.
 *
 * There are two ways, and a phone never goes both. From One UI 6.1 on, Samsung has one of its own for every lock screen
 * wallpaper, but switched off on most phones; this switches it on. Before that, Android can show a live wallpaper there,
 * but only one that comes with the system, and Samsung hides even that one; this lifts those limits for our wallpapers.
 *
 * Vector (the successor of LSPosed) loads this class into the system and into System UI. Without Vector nothing here is
 * ever used.
 */
class AodModule : XposedModule() {
    private var isSamsungsWay = false

    /** Chooses the way for this phone. Returns false if it needs no help. */
    private fun chooseWay(loader: ClassLoader): Boolean {
        val version = loader.loadClass("android.os.Build\$VERSION").getField("SEM_PLATFORM_INT").getInt(null)
        if (version < ONE_UI_6_1) return true
        val type = loader.loadClass("com.samsung.android.feature.SemFloatingFeature")
        @Suppress("UNCHECKED_CAST")
        val features = type.getDeclaredField("mFeatureList").apply { isAccessible = true }
            .get(type.getMethod("getInstance").invoke(null)) as MutableMap<String, String>
        if ((features[FULL_SCREEN]?.toIntOrNull() ?: 0) > 0) return false
        features[FULL_SCREEN] = "1"
        features[REFRESH_RATE] = "0" // one that does not change, because panels not made for that flicker
        isSamsungsWay = true
        return true
    }

    override fun onSystemServerStarting(param: SystemServerStartingParam) = change("the system") {
        val system = param.classLoader
        if (!chooseWay(system)) return@change
        if (isSamsungsWay) {
            change("the order of the windows") {
                // One UI 6.1 made a copy of Samsung's switch before this could change it.
                system.loadClass("com.samsung.android.rune.CoreRune").declaredFields.find { it.name == "FW_INFINITY_WALLPAPER_IN_AOD" }
                    ?.apply { isAccessible = true }?.setBoolean(null, true)
            }
            change("the permission check") { allow(SAMSUNGS_WAY, system) }
        } else {
            change("the permission check") { allow(AMBIENT_WALLPAPER, system) }
            change("the moment before the AOD") { keepWallpaperWhileFallingAsleep(system) }
        }
    }

    /** Our packages that use ambient mode. */
    private val onAod = Collections.synchronizedSet(mutableSetOf<String?>())

    /** The system asks whether a wallpaper may use ambient mode. Ours may. The app asks too, to see which way works. */
    private fun allow(permission: String, system: ClassLoader) {
        val type = system.loadClass("com.android.server.pm.permission.PermissionManagerService")
        hook(type.declaredMethods.single { it.name == "checkPermission" }).intercept(Hooker { chain ->
            // The permission and the package; which one comes first differs between Android versions.
            val ours = chain.args.find(::isOurPackage)
            if (permission !in chain.args || ours == null) return@Hooker chain.proceed()
            onAod += ours as String
            PackageManager.PERMISSION_GRANTED
        })
    }

    /** Between the home screen and the AOD no window wants a wallpaper for a moment, and it would flash black. */
    private fun keepWallpaperWhileFallingAsleep(system: ClassLoader) {
        val type = system.loadClass("com.android.server.wm.WallpaperWindowToken")
        val windows = system.loadClass("com.android.server.wm.WindowContainer").getDeclaredField("mChildren").apply { isAccessible = true }
        val owner = system.loadClass("com.android.server.wm.WindowState").getDeclaredMethod("getOwningPackage").apply { isAccessible = true }
        val service = system.loadClass("com.android.server.wm.WindowContainer").getDeclaredField("mWmService").apply { isAccessible = true }
        val power = system.loadClass("com.android.server.wm.WindowManagerService").getDeclaredField("mPowerManager").apply { isAccessible = true }
        val keep = Hooker { chain ->
            val token = chain.thisObject
            val stay = chain.getArg(0) == false &&
                (windows.get(token) as List<*>).any { owner.invoke(it) in onAod } &&
                !(power.get(service.get(token)) as PowerManager).isInteractive
            if (stay) chain.proceed(arrayOf(true)) else chain.proceed()
        }
        for (name in listOf("updateWallpaperWindows", "setVisibility", "commitVisibility")) {
            hook(type.getDeclaredMethod(name, Boolean::class.java)).intercept(keep)
        }
        // Android compiled the short ones into these, past the hooks.
        type.declaredMethods.forEach(::deoptimize)
        system.loadClass("com.android.server.wm.WallpaperController").declaredMethods
            .filter { it.name.startsWith("updateWallpaper") || it.name == "hideWallpapers" }.forEach(::deoptimize)
    }

    private fun isOurPackage(name: Any?) = (name as? String)?.startsWith(OUR_PACKAGES) == true

    /** Whether the wallpaper in use goes Android's way to the Always On Display, so whether it is one of ours. */
    private var isOurs = { false }

    /** Samsung's reasons, one bit each, why the panel must not be lit only where the clock is. */
    private var reasonsForWholePanel: Field? = null

    private var isSystemUiChanged = false

    override fun onPackageReady(param: PackageReadyParam) {
        // Samsung loads its AOD app into System UI too. Vector reports that later, and under the same name.
        if (param.packageName != "com.android.systemui" || isSystemUiChanged) return
        isSystemUiChanged = true
        change("System UI") {
            val systemUi = param.classLoader
            if (!chooseWay(systemUi)) return@change
            if (isSamsungsWay) helpSamsung(systemUi) else goAndroidsWay(systemUi)
            change("the panel") { keepPanelAwake(systemUi) }
            change("the AOD app") { changeAodApp(systemUi) }
        }
    }

    /** What the phones lack whose maker did not switch its own way on. */
    private fun helpSamsung(systemUi: ClassLoader) {
        change("the light") {
            // Without its table for the surrounding light the wallpaper is almost black.
            val type = systemUi.loadClass("android.util.Spline")
            hook(type.getDeclaredMethod("createSpline", FloatArray::class.java, FloatArray::class.java)).intercept(Hooker { chain ->
                if (chain.args.all { it == null }) chain.proceed(arrayOf(LUX, NITS)) else chain.proceed()
            })
        }
        change("the black layer") {
            // It only goes away on phones that know where their power button is.
            systemUi.loadClass("com.android.systemui.util.DeviceType").getDeclaredField("supportLightReveal").apply { isAccessible = true }.setInt(null, 1)
        }
    }

    private fun goAndroidsWay(systemUi: ClassLoader) {
        change("the kind of wallpaper") {
            val type = systemUi.loadClass("com.android.systemui.statusbar.phone.ScrimState")
            val aod = type.getField("AOD") // Its value is read later: System UI must not start this class too early.
            val supported = type.getDeclaredField("mWallpaperSupportsAmbientMode").apply { isAccessible = true }
            isOurs = { supported.getBoolean(aod.get(null)) }
        }
        change("the time limit") {
            // System UI hides the wallpaper again after a few seconds.
            val type = systemUi.loadClass("com.android.systemui.statusbar.phone.ScrimController")
            hook(type.getDeclaredMethod("onHideWallpaperTimeout")).intercept(Hooker { chain -> if (isOurs()) null else chain.proceed() })
        }
        change("the way there") {
            // Samsung goes there without a dark moment only from the lock screen. Let it do the same from everywhere.
            val type = systemUi.loadClass("com.android.systemui.statusbar.phone.DozeParameters")
            val alwaysOn = type.getDeclaredMethod("getAlwaysOn")
            hook(type.getDeclaredMethod("setControlScreenOffAnimation", Boolean::class.java)).intercept(Hooker { chain ->
                chain.proceed(arrayOf(chain.getArg(0) == true || isOurs() && alwaysOn.invoke(chain.thisObject) == true))
            })
        }
    }

    /** Samsung's AOD app lives inside System UI, but with a class loader of its own, and a new one after every update. */
    private fun changeAodApp(systemUi: ClassLoader) {
        val type = systemUi.loadClass("com.android.systemui.doze.PluginAODManager")
        var aodApp: Class<*>? = null
        hook(type.declaredMethods.single { it.name == "setAODPlugin" }).intercept(Hooker { chain ->
            chain.args.last()?.javaClass?.takeIf { it != aodApp }?.let {
                aodApp = it
                change("the window") { keepWallpaperVisible(it) }
                change("the lit part") { reasonsForWholePanel = findReasons(it.classLoader!!) }
            }
            chain.proceed()
        })
    }

    /** The AOD app tells the system that no wallpaper is needed behind it. */
    private fun keepWallpaperVisible(aodApp: Class<*>) {
        val apply = aodApp.getMethod("applyAODFlags", WindowManager.LayoutParams::class.java, Boolean::class.java, Boolean::class.java)
        hook(apply).intercept(Hooker { chain ->
            chain.proceed().also {
                lightWholePanel()
                val isDozing = chain.getArg(1) == true
                if (isDozing && isOurs()) (chain.getArg(0) as WindowManager.LayoutParams).run { flags = flags or WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER }
            }
        })
    }

    /** They are in a class whose name is scrambled since One UI 5, but no other one has just a number and two rectangles. */
    private fun findReasons(aodApp: ClassLoader): Field {
        val apk = systemUiContext().packageManager.getApplicationInfo("com.samsung.android.app.aodservice", 0).sourceDir
        val name = ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { it.name.endsWith(".dex") }
                .firstNotNullOf { DexReader.findClass(zip.getInputStream(it).readBytes(), listOf("I", RECTANGLE, RECTANGLE)) }
        }
        return aodApp.loadClass(name).declaredFields.single { it.type == Int::class.java && !Modifier.isFinal(it.modifiers) }.apply { isAccessible = true }
    }

    private fun lightWholePanel() {
        val field = reasonsForWholePanel ?: return
        val others = field.getInt(null) and OUR_REASON.inv()
        field.setInt(null, if (isSamsungsWay || isOurs()) others or OUR_REASON else others)
    }

    /**
     * Lets the panel go to its low power mode only when nobody looks at the phone any more. On the way it is dark for a moment,
     * which looks like a blink, and in that mode it shows no more than 30 pictures per second, too few for the wallpaper's
     * animation. By itself One UI goes there at once from the home screen, and after 6 seconds from the lock screen.
     */
    private fun keepPanelAwake(systemUi: ClassLoader) {
        val type = systemUi.loadClass("com.android.systemui.doze.DozeScreenState")
        val apply = type.getDeclaredMethod("applyScreenState", Int::class.java, Boolean::class.java)
        val withHook = getInvoker(apply)
        val handler = Handler(Looper.getMainLooper())
        var start = -LOOKED_AT
        hook(apply).intercept(Hooker { chain ->
            handler.removeCallbacksAndMessages(null)
            lightWholePanel() // Samsung forgets the reasons at every start
            if (chain.getArg(0) != Display.STATE_DOZE_SUSPEND) start = if (chain.getArg(0) == Display.STATE_ON) SystemClock.uptimeMillis() else -LOOKED_AT
            if (chain.getArg(0) != Display.STATE_DOZE_SUSPEND || !isOurs()) return@Hooker chain.proceed()
            val left = start + LOOKED_AT - SystemClock.uptimeMillis()
            if (left > 0) {
                val screen = chain.thisObject
                handler.postDelayed({ withHook.invoke(screen, Display.STATE_DOZE_SUSPEND, false) }, left)
                return@Hooker null
            }
            chain.proceed()
        })
        // Android compiled the method into these, past the hook. From One UI 6.0 on, the later change is only in the last one.
        type.declaredMethods.filter { it.name == "transitionTo" || it.name == "applyPendingScreenState" }.forEach(::deoptimize)
        systemUi.loadClass("com.android.systemui.doze.DozeScreenState\$\$ExternalSyntheticLambda0").declaredMethods.forEach(::deoptimize)
    }

    private fun systemUiContext() = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as Context

    /** A One UI version may lack one of these places. The phone must work as before then. */
    private fun change(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) { // also what is missing inside of a class
            log(Log.WARN, TAG, "Could not change $what", e)
        }
    }

    companion object {
        /** Granted to our packages where they have to go Android's way. */
        const val AMBIENT_WALLPAPER = "android.permission.AMBIENT_WALLPAPER"

        /** Granted to our packages where Samsung's way is switched on. Only this module knows this name. */
        const val SAMSUNGS_WAY = "aod.samsungsuperwallpapers.SAMSUNGS_WAY"

        /** Samsung's own switch for it: more than 0 on phones that need no help. */
        const val FULL_SCREEN = "SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_FULLSCREEN"

        /** The first version that has Samsung's way. */
        const val ONE_UI_6_1 = 150_100
        private const val OUR_PACKAGES = "io.github.huseyinymk.superwallpapers"
        private const val LOOKED_AT = 10_000L
        private const val OUR_REASON = 1 shl 20
        private const val TAG = "SuperWallpapers"
        private const val REFRESH_RATE = "SEC_FLOATING_FEATURE_LCD_CONFIG_AOD_REFRESH_RATE"
        private const val RECTANGLE = "Landroid/graphics/Rect;"

        /** How bright the panel is in how much light: the values of the Galaxy S24. */
        private val LUX = floatArrayOf(0f, 1f, 10f, 30f, 50f, 100f, 500f, 1000f, 2000f, 3000f)
        private val NITS = floatArrayOf(2f, 5f, 10f, 55f, 64f, 82f, 139f, 198f, 331f, 490f)
    }
}
