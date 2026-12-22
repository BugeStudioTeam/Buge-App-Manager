// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import java.util.WeakHashMap

object CornerPressAnimator {

    private const val PRESSED_RADIUS_DP = 24f

    private val buttonStates = WeakHashMap<View, ButtonState>()

    fun apply(view: View, topRadiusDp: Float, bottomRadiusDp: Float) {
        (view.tag as? State)?.animator?.cancel()
        val density = view.resources.displayMetrics.density
        val original = floatArrayOf(
            topRadiusDp * density,
            topRadiusDp * density,
            bottomRadiusDp * density,
            bottomRadiusDp * density
        )
        val color = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerHigh)
        val drawable = MaterialShapeDrawable().apply {
            fillColor = ColorStateList.valueOf(color)
            shapeAppearanceModel = model(original)
        }
        view.background = drawable
        val state = State(original)
        view.tag = state
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (v.isClickable) {
                        val pressed = PRESSED_RADIUS_DP * v.resources.displayMetrics.density
                        animate(v, state, floatArrayOf(pressed, pressed, pressed, pressed))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animate(v, state, original)
                }
            }
            false
        }
    }

    fun applyButtonPress(button: MaterialButton, pressedRadiusDp: Float = 8f) {
        val pressedRadius = pressedRadiusDp * button.resources.displayMetrics.density
        val state = ButtonState(button.shapeAppearanceModel, pressedRadius)
        buttonStates[button] = state
        button.setOnTouchListener { view, event ->
            val materialButton = view as? MaterialButton ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val bounds = RectF(
                        0f,
                        0f,
                        materialButton.width.toFloat(),
                        materialButton.height.toFloat()
                    )
                    val originalRadii = floatArrayOf(
                        state.originalModel.topLeftCornerSize.getCornerSize(bounds),
                        state.originalModel.topRightCornerSize.getCornerSize(bounds),
                        state.originalModel.bottomRightCornerSize.getCornerSize(bounds),
                        state.originalModel.bottomLeftCornerSize.getCornerSize(bounds)
                    )
                    state.originalRadii = originalRadii
                    if (state.currentRadii == null) {
                        state.currentRadii = originalRadii.copyOf()
                    }
                    animateButton(
                        materialButton,
                        state,
                        floatArrayOf(
                            state.pressedRadius,
                            state.pressedRadius,
                            state.pressedRadius,
                            state.pressedRadius
                        )
                    )
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    state.originalRadii?.let { original ->
                        animateButton(materialButton, state, original)
                    }
                }
            }
            false
        }
    }

    private fun animateButton(button: MaterialButton, state: ButtonState, target: FloatArray) {
        val start = state.currentRadii?.copyOf() ?: target.copyOf()
        state.animator?.cancel()
        state.animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 120
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                val radii = FloatArray(4) { index ->
                    start[index] + (target[index] - start[index]) * fraction
                }
                button.shapeAppearanceModel = model(radii)
                state.currentRadii = radii
            }
            start()
        }
    }

    private fun animate(view: View, state: State, target: FloatArray) {
        val drawable = view.background as? MaterialShapeDrawable ?: return
        state.animator?.cancel()
        val start = state.current.copyOf()
        state.animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                val radii = FloatArray(4) { index -> start[index] + (target[index] - start[index]) * fraction }
                drawable.shapeAppearanceModel = model(radii)
                state.current = radii
            }
            start()
        }
    }

    private fun model(radii: FloatArray): ShapeAppearanceModel {
        return ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.ROUNDED, radii[0])
            .setTopRightCorner(CornerFamily.ROUNDED, radii[1])
            .setBottomRightCorner(CornerFamily.ROUNDED, radii[2])
            .setBottomLeftCorner(CornerFamily.ROUNDED, radii[3])
            .build()
    }

    private class State(val original: FloatArray) {
        var current: FloatArray = original.copyOf()
        var animator: ValueAnimator? = null
    }

    private class ButtonState(
        val originalModel: ShapeAppearanceModel,
        val pressedRadius: Float
    ) {
        var originalRadii: FloatArray? = null
        var currentRadii: FloatArray? = null
        var animator: ValueAnimator? = null
    }
}
