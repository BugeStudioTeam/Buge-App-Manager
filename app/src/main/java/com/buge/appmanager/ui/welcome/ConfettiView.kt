// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui.welcome

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import java.util.Random

class ConfettiView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particles = mutableListOf<Particle>()
    private val random = Random()
    private var animator: ValueAnimator? = null
    private var progress = 0f

    private val colors = intArrayOf(
        Color.parseColor("#FF6B6B"),
        Color.parseColor("#FFD93D"),
        Color.parseColor("#6BCB77"),
        Color.parseColor("#4D96FF"),
        Color.parseColor("#B983FF"),
        Color.parseColor("#FF9F45"),
        Color.parseColor("#00C2A8")
    )

    private data class Particle(
        val x: Float,
        val y: Float,
        val vx: Float,
        val vy: Float,
        val size: Float,
        val color: Int,
        val rotation: Float,
        val rotationSpeed: Float,
        val isCircle: Boolean
    )

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = View.INVISIBLE
    }

    fun start() {
        if (width == 0 || height == 0) {
            post { start() }
            return
        }
        animator?.cancel()
        particles.clear()
        spawnSide(fromLeft = true)
        spawnSide(fromLeft = false)
        progress = 0f
        visibility = View.VISIBLE
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500L
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    visibility = View.INVISIBLE
                    particles.clear()
                }
            })
            this.start()
        }
    }

    private fun spawnSide(fromLeft: Boolean) {
        val density = resources.displayMetrics.density
        val baseX = if (fromLeft) 0f else width.toFloat()
        val direction = if (fromLeft) 1f else -1f
        repeat(16) {
            particles.add(
                Particle(
                    x = baseX,
                    y = height * (0.35f + random.nextFloat() * 0.35f),
                    vx = direction * (120f + random.nextFloat() * 260f) * density,
                    vy = -(240f + random.nextFloat() * 520f) * density,
                    size = (5f + random.nextFloat() * 7f) * density,
                    color = colors[random.nextInt(colors.size)],
                    rotation = random.nextFloat() * 360f,
                    rotationSpeed = (random.nextFloat() - 0.5f) * 900f,
                    isCircle = random.nextBoolean()
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (particles.isEmpty()) return
        val seconds = progress * 1.5f
        val gravity = 900f * resources.displayMetrics.density
        paint.alpha = ((1f - progress) * 255).toInt().coerceIn(0, 255)
        particles.forEach { particle ->
            val x = particle.x + particle.vx * seconds
            val y = particle.y + particle.vy * seconds + 0.5f * gravity * seconds * seconds
            paint.color = particle.color
            canvas.save()
            canvas.translate(x, y)
            canvas.rotate(particle.rotation + particle.rotationSpeed * seconds)
            if (particle.isCircle) {
                canvas.drawCircle(0f, 0f, particle.size / 2f, paint)
            } else {
                canvas.drawRect(
                    -particle.size / 2f,
                    -particle.size / 2f,
                    particle.size / 2f,
                    particle.size / 2f,
                    paint
                )
            }
            canvas.restore()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
