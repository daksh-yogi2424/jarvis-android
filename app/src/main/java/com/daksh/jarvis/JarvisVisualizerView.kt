package com.daksh.jarvis

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

class JarvisVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barCount = 64
    private val currentHeights = FloatArray(barCount)
    private val targetHeights = FloatArray(barCount)

    private var isSpeaking = false
    private var isListening = false
    private var phase = 0f

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3300E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    /** Call this from Android Visualizer.OnDataCaptureListener when Jarvis speaks */
    fun updateFftData(fft: ByteArray) {
        val usableLength = min(fft.size / 2, barCount)
        for (i in 0 until barCount) {
            val idx = if (i < barCount / 2) i else barCount - 1 - i
            val binIndex = (idx % max(1, usableLength)) * 2
            val real = if (binIndex < fft.size) fft[binIndex].toFloat() else 0f
            val imag = if (binIndex + 1 < fft.size) fft[binIndex + 1].toFloat() else 0f
            val magnitude = hypot(real, imag)
            targetHeights[i] = (magnitude * 1.4f).coerceIn(6f, 110f)
        }
    }

    fun setState(speaking: Boolean, listening: Boolean) {
        isSpeaking = speaking
        isListening = listening
        if (!speaking) {
            for (i in 0 until barCount) targetHeights[i] = 4f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = min(width, height) * 0.24f

        phase += if (isSpeaking) 0.12f else 0.03f

        // 1. Soft cyan glow behind the orb
        glowPaint.shader = RadialGradient(
            cx, cy, baseRadius * 2.1f,
            intArrayOf(Color.parseColor("#4400E5FF"), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, baseRadius * 2.1f, glowPaint)

        // 2. Inner glowing core & outer HUD rings
        val breathe = sin(phase) * (if (isSpeaking) 6f else 3f)
        canvas.drawCircle(cx, cy, baseRadius + breathe, corePaint)
        canvas.drawCircle(cx, cy, baseRadius * 1.22f, ringPaint)
        canvas.drawCircle(cx, cy, baseRadius * 1.38f, ringPaint)

        // 3. Gliding radial frequency bars
        val angleStep = (2.0 * PI / barCount).toFloat()
        for (i in 0 until barCount) {
            if (isSpeaking && targetHeights[i] < 10f) {
                val wave = (sin(phase * 2.2f + i * 0.45f) + 1f) * 0.5f
                val pulse = (sin(phase * 1.3f - i * 0.2f) + 1f) * 0.5f
                targetHeights[i] = 14f + (wave * pulse * 68f)
            } else if (isListening && !isSpeaking) {
                targetHeights[i] = 6f + (sin(phase + i * 0.3f) + 1f) * 5f
            }

            // Smooth gliding (faster up, softer down)
            val speed = if (targetHeights[i] > currentHeights[i]) 0.35f else 0.14f
            currentHeights[i] += (targetHeights[i] - currentHeights[i]) * speed

            val angle = i * angleStep - (PI / 2).toFloat()
            val startR = baseRadius * 1.44f
            val endR = startR + currentHeights[i]

            val startX = cx + cos(angle) * startR
            val startY = cy + sin(angle) * startR
            val endX = cx + cos(angle) * endR
            val endY = cy + sin(angle) * endR

            barPaint.color = if (isSpeaking) {
                Color.parseColor("#00E5FF")
            } else {
                Color.parseColor("#5500E5FF")
            }
            canvas.drawLine(startX, startY, endX, endY, barPaint)
        }

        postInvalidateOnAnimation()
    }
}
