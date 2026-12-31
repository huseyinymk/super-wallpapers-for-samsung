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

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import java.io.File
import java.util.UUID

/**
 * Installs and removes wallpapers; the results are `PackageInstaller.STATUS_...` values.
 *
 * @param isInFront whether the user sees this app, with no question of Android in front of it
 * @param confirm opens Android's own confirmation dialog, which every change needs
 */
class PackageChanges(private val context: Context, private val isInFront: Flow<Boolean>, private val confirm: (Intent) -> Unit) {
    private val installer = context.packageManager.packageInstaller

    /** Android lets the user decide per app whether it may install others. */
    val mayInstall get() = context.packageManager.canRequestPackageInstalls()

    suspend fun install(apk: File, packageName: String): Int {
        // Left over when the app was closed in the middle of an installation; Android would show their dialog again.
        installer.mySessions.forEach { abandon(it.sessionId) }
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                return awaitResult { session.commit(it) }
            }
        } catch (e: Exception) { // no space, or cancelled
            abandon(id)
            throw e
        }
    }

    private fun abandon(session: Int) {
        try {
            installer.abandonSession(session)
        } catch (e: SecurityException) {
            // Android answers this for a session that has just ended by itself.
        }
    }

    suspend fun uninstall(packageName: String) = awaitResult { installer.uninstall(packageName, it) }

    /**
     * One UI 4.1 never answers when Play Protect needs more than 17 seconds, together with the time its question is open. So the
     * wait ends when nothing happens while the user looks at this app.
     */
    private suspend fun awaitResult(start: (IntentSender) -> Unit): Int {
        val silence = channelFlow {
            isInFront.collectLatest {
                if (!it) return@collectLatest
                delay(PATIENCE)
                send(NO_ANSWER)
            }
        }.flowOn(Dispatchers.Main) // whose clock stands still while the phone sleeps
        return merge(flow { emit(awaitAnswer(start)) }, silence).first()
    }

    private suspend fun awaitAnswer(start: (IntentSender) -> Unit): Int {
        val answer = CompletableDeferred<Int>()
        val action = "${context.packageName}.${UUID.randomUUID()}"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    @Suppress("DEPRECATION") // The typed getter needs Android 13.
                    confirm(intent.getParcelableExtra(Intent.EXTRA_INTENT)!!)
                } else {
                    answer.complete(status)
                }
            }
        }
        // The result comes from the system through our own PendingIntent, so no other app needs to reach this.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(action).setPackage(context.packageName)
        try {
            start(PendingIntent.getBroadcast(context, 0, intent, flags).intentSender)
            return answer.await()
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    companion object {
        /** Android's own name for this value, `STATUS_FAILURE_TIMEOUT`, needs Android 14. */
        const val NO_ANSWER = 8

        /** After those 17 seconds an installation took up to 7 more on a Galaxy S10 5G. */
        private const val PATIENCE = 45_000L
    }
}
