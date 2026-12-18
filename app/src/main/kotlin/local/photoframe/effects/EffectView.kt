package local.photoframe.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import local.photoframe.core.config.Effect
import local.photoframe.core.effects.EffectSettings
import java.util.Random
import kotlin.math.sin

/**
 * Snow or confetti over the photos (overlay-effects spec, design D9).
 *
 * Driven by [Choreographer] at 30 fps or less. Sprites are drawn once per
 * colour and particles live in fixed arrays, so a frame allocates nothing.
 * Frame callbacks run only while an effect is set and the view is visible on
 * a visible window, so a hidden view or a screen that is off costs nothing.
 */
class EffectView(
    context: Context,
) : View(context),
    Choreographer.FrameCallback {
    private val choreographer = Choreographer.getInstance()
    private val density = resources.displayMetrics.density
    private val random = Random()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    private var effect = Effect.NONE
    private var settings: EffectSettings? = null
    private var sprites: Array<Bitmap> = emptyArray()
    private var running = false
    private var lastFrameNanos = 0L
    private var spawnDebt = 0f

    private var count = 0
    private var x = FloatArray(0)
    private var y = FloatArray(0)
    private var size = FloatArray(0)
    private var fall = FloatArray(0)
    private var motion = FloatArray(0) // drift (snow) or rotation speed (confetti)
    private var phase = FloatArray(0) // sway phase (snow) or angle (confetti)
    private var sprite = IntArray(0)

    /** Frame callbacks run since the last reset; read by instrumented tests. */
    @Volatile
    var frameCallbacks = 0

    /** Starts [effect] with [settings], or stops any effect when either is null or none. */
    fun setEffect(
        effect: Effect?,
        settings: EffectSettings?,
    ) {
        if (effect == this.effect && settings == this.settings) return
        sprites.forEach { it.recycle() }
        this.effect = if (settings == null) Effect.NONE else effect ?: Effect.NONE
        this.settings = settings.takeIf { this.effect != Effect.NONE }
        val s = this.settings
        val n = s?.maxParticles ?: 0
        x = FloatArray(n)
        y = FloatArray(n)
        size = FloatArray(n)
        fall = FloatArray(n)
        motion = FloatArray(n)
        phase = FloatArray(n)
        sprite = IntArray(n)
        count = 0
        spawnDebt = 0f
        sprites = if (s == null) emptyArray() else Array(s.colors.size) { drawSprite(s.colors[it], s.sizeDp.max) }
        updateRunning()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateRunning()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        updateRunning()
    }

    override fun onVisibilityChanged(
        changedView: View,
        visibility: Int,
    ) {
        super.onVisibilityChanged(changedView, visibility)
        updateRunning()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateRunning()
    }

    private fun updateRunning() {
        val run = settings != null && isAttachedToWindow && isShown && windowVisibility == VISIBLE
        if (run == running) return
        running = run
        choreographer.removeFrameCallback(this)
        if (run) {
            lastFrameNanos = 0L
            choreographer.postFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        frameCallbacks++
        if (!running) return
        choreographer.postFrameCallback(this)
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameTimeNanos
            return
        }
        val elapsed = frameTimeNanos - lastFrameNanos
        if (elapsed < MIN_FRAME_NANOS) return
        lastFrameNanos = frameTimeNanos
        step(minOf(elapsed / 1e9f, MAX_STEP_SECONDS))
        invalidate()
    }

    private fun step(dt: Float) {
        val s = settings ?: return
        spawnDebt += s.spawnPerSecond * dt
        while (spawnDebt >= 1f && count < s.maxParticles) {
            spawn(s)
            spawnDebt -= 1f
        }
        if (count == s.maxParticles) spawnDebt = 0f
        var i = 0
        while (i < count) {
            y[i] += fall[i] * dt
            if (effect == Effect.SNOW) {
                phase[i] += dt * SWAY_RADIANS_PER_SECOND
                x[i] += motion[i] * sin(phase[i]) * dt
            } else {
                phase[i] += motion[i] * dt
            }
            if (y[i] - size[i] > height) remove(i) else i++
        }
    }

    private fun spawn(s: EffectSettings) {
        val i = count++
        size[i] = pick(s.sizeDp.min, s.sizeDp.max) * density
        x[i] = random.nextFloat() * width
        y[i] = -size[i]
        fall[i] = pick(s.fallSpeedDpPerSecond.min, s.fallSpeedDpPerSecond.max) * density
        val range = if (effect == Effect.SNOW) s.driftDpPerSecond else s.rotationDegreesPerSecond
        val scale = if (effect == Effect.SNOW) density else 1f
        motion[i] =
            (if (range == null) 0f else pick(range.min, range.max) * scale) * (if (random.nextBoolean()) 1 else -1)
        phase[i] = random.nextFloat() * FULL_TURN
        sprite[i] = random.nextInt(sprites.size)
    }

    private fun remove(i: Int) {
        val last = --count
        x[i] = x[last]
        y[i] = y[last]
        size[i] = size[last]
        fall[i] = fall[last]
        motion[i] = motion[last]
        phase[i] = phase[last]
        sprite[i] = sprite[last]
    }

    private fun pick(
        min: Float,
        max: Float,
    ) = min + random.nextFloat() * (max - min)

    override fun onDraw(canvas: Canvas) {
        for (i in 0 until count) {
            val half = size[i] / 2
            if (effect == Effect.SNOW) {
                dst.set(x[i] - half, y[i] - half, x[i] + half, y[i] + half)
                canvas.drawBitmap(sprites[sprite[i]], null, dst, paint)
            } else {
                // A paper strip twice as long as wide, rotating as it falls.
                dst.set(-half, -half / 2, half, half / 2)
                canvas.save()
                canvas.translate(x[i], y[i])
                canvas.rotate(phase[i])
                canvas.drawBitmap(sprites[sprite[i]], null, dst, paint)
                canvas.restore()
            }
        }
    }

    private fun drawSprite(
        color: Int,
        maxSizeDp: Float,
    ): Bitmap {
        val px = maxOf(2, (maxSizeDp * density).toInt())
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (effect == Effect.SNOW) {
            // A soft flake: solid centre fading to transparent at the edge.
            val r = px / 2f
            p.shader =
                RadialGradient(
                    r,
                    r,
                    r,
                    intArrayOf(color, color, color and 0x00FFFFFF),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            canvas.drawCircle(r, r, r, p)
        } else {
            p.color = color
            canvas.drawRect(0f, 0f, px.toFloat(), px.toFloat(), p)
        }
        return bitmap
    }

    private companion object {
        // Slightly under 1/30 s, so a 60 Hz display draws every second vsync.
        const val MIN_FRAME_NANOS = 30_000_000L
        const val MAX_STEP_SECONDS = 0.1f
        const val SWAY_RADIANS_PER_SECOND = 1.5f
        const val FULL_TURN = 360f
    }
}
