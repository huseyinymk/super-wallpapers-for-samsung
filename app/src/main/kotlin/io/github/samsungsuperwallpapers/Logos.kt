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

import android.animation.ValueAnimator
import androidx.compose.animation.core.EaseInOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** A star in ic_launcher_foreground.xml, which is 108 units wide, and how many milliseconds it twinkles from light to light. */
private class Star(val x: Float, val y: Float, val radius: Float, val period: Float)

private val STARS = listOf(Star(76f, 33f, 1.5f, 1800f), Star(33f, 45f, 1.2f, 1400f), Star(73f, 52f, 1f, 2200f))
private const val TWINKLE_STEP = 100L

/**
 * The milliseconds something has moved. Android draws the whole screen again for every change, so it goes on in a [step] instead
 * of with every frame of the display, and not at all while [isBusy], in the background, or when Android's animations are off.
 */
@Composable
private fun time(step: Long, isBusy: () -> Boolean): LongState {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val time = remember { mutableLongStateOf(0) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (ValueAnimator.areAnimatorsEnabled()) {
                delay(step)
                if (!isBusy()) time.longValue += step
            }
        }
    }
    return time
}

/** The app's icon with twinkling stars. */
@Composable
fun Logo(modifier: Modifier, isBusy: () -> Boolean = { false }) = Box(modifier.clip(RoundedCornerShape(30)), Alignment.Center) {
    val time by time(TWINKLE_STEP, isBusy)
    Image(
        painterResource(R.drawable.ic_launcher_foreground), null,
        // Launchers show the middle two thirds of an icon. The colours are those of ic_launcher_background.xml.
        Modifier.fillMaxSize().scale(1.5f).background(Brush.verticalGradient(listOf(SKY_TOP, SKY_BOTTOM))).drawWithContent {
            drawContent()
            for (star in STARS) {
                // The sky covers the star, from not at all to nearly all of it.
                val cover = 0.45f * (1 - cos(2 * PI.toFloat() * time / star.period))
                val unit = size.width / 108
                drawCircle(lerp(SKY_TOP, SKY_BOTTOM, star.y / 108), (star.radius + 0.4f) * unit, Offset(star.x, star.y) * unit, cover)
            }
        },
    )
}

private val SKY_TOP = Color(0xFF101B3D)
private val SKY_BOTTOM = Color(0xFF03050D)

/** The strokes of the Y in ic_yamakoglu.xml, which is 64 units wide, from the foot to the end of each arm. */
private val ARMS = listOf(18f, 46f).map { end ->
    PathMeasure().apply { setPath(Path().apply { moveTo(32f, 49f); lineTo(32f, 34f); lineTo(end, 16f) }, false) }
}
private val CYAN = Color(0xFF22D3EE)
private const val FLOW_STEP = 50L
private const val FLOW_PERIOD = 2800

/** The logo of yamakoglu.com, moving as on the site: light flows up the Y, and the dot beats. */
@Composable
fun SiteLogo(modifier: Modifier, isBusy: () -> Boolean = { false }) {
    val time by time(FLOW_STEP, isBusy)
    Image(painterResource(R.drawable.ic_yamakoglu), null, modifier.drawWithContent {
        drawContent()
        val part = time % FLOW_PERIOD / FLOW_PERIOD.toFloat()
        val light = Path()
        val start = part / 0.62f * 1.4f - 0.4f
        for (arm in ARMS) arm.getSegment(arm.length * start, arm.length * (start + 0.4f), light)
        val beat = EaseInOut.transform(1 - abs(2 * part - 1))
        scale(size.width / 64, Offset.Zero) {
            drawPath(light, CYAN, minOf(part / 0.06f, (0.62f - part) / 0.14f).coerceIn(0f, 1f), Stroke(4.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(CYAN, 3 * (1 + 0.22f * beat), Offset(46f, 46f), 0.85f + 0.15f * beat)
        }
    })
}
