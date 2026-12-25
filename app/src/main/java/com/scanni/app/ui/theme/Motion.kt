package com.scanni.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

/** The only durations and curves in the app. No springs, no overshoot. */
object Motion {
    private val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private val landing = CubicBezierEasing(0.3f, 0f, 0f, 1f)
    private val leaving = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    fun <T> press(): TweenSpec<T> = tween(90, easing = LinearEasing)
    fun <T> quick(): TweenSpec<T> = tween(160, easing = standard)
    fun <T> move(): TweenSpec<T> = tween(240, easing = standard)
    fun <T> land(): TweenSpec<T> = tween(320, easing = landing)
    fun <T> exit(): TweenSpec<T> = tween(160, easing = leaving)
}
