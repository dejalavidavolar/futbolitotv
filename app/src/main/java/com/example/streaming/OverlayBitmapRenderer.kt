package com.example.streaming

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardPosition
import com.example.model.ScoreboardStyle

/**
 * Renders the live broadcast scoreboard, channel watermark, sponsor badge, lower-third,
 * and event alert banners into a reusable transparent ARGB bitmap for zero-allocation GPU compositing.
 */
class OverlayBitmapRenderer(
    private val width: Int,
    private val height: Int,
) {
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)

    private val scale = width / 1280f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * scale
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val textRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    @Synchronized
    fun render(match: MatchState, overlay: OverlayConfig) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val margin = 36f * scale

        if (overlay.showScoreboard) {
            drawScoreboard(match, overlay, margin)
        }
        if (overlay.showWatermark && overlay.watermarkText.isNotBlank()) {
            drawWatermark(overlay.watermarkText, margin)
        }
        if (overlay.showSponsor && overlay.sponsorText.isNotBlank()) {
            drawSponsor(overlay.sponsorText, margin)
        }
        if (overlay.showLowerThird && overlay.lowerThirdText.isNotBlank()) {
            drawLowerThird(overlay.lowerThirdText, margin)
        }
        match.activeBanner?.let { banner ->
            drawEventBanner(banner.title, banner.subtitle, banner.accentColorArgb.toInt(), margin)
        }
    }

    private fun drawScoreboard(match: MatchState, overlay: OverlayConfig, margin: Float) {
        val barWidth = when (overlay.style) {
            ScoreboardStyle.MINIMAL -> 350f * scale
            ScoreboardStyle.MODERN -> 440f * scale
            ScoreboardStyle.CLASSIC -> 470f * scale
        }
        val barHeight = when (overlay.style) {
            ScoreboardStyle.MINIMAL -> 52f * scale
            ScoreboardStyle.MODERN -> 62f * scale
            ScoreboardStyle.CLASSIC -> 60f * scale
        }
        val corner = when (overlay.style) {
            ScoreboardStyle.MINIMAL -> 26f * scale
            ScoreboardStyle.MODERN -> 14f * scale
            ScoreboardStyle.CLASSIC -> 4f * scale
        }

        val left = when (overlay.position) {
            ScoreboardPosition.TOP_LEFT, ScoreboardPosition.BOTTOM_LEFT -> margin
            ScoreboardPosition.TOP_CENTER, ScoreboardPosition.BOTTOM_CENTER -> (width - barWidth) / 2f
        }
        val top = when (overlay.position) {
            ScoreboardPosition.TOP_LEFT, ScoreboardPosition.TOP_CENTER -> margin
            ScoreboardPosition.BOTTOM_LEFT, ScoreboardPosition.BOTTOM_CENTER -> height - margin - barHeight -
                if (overlay.showLowerThird) 54f * scale else 0f
        }

        val rect = RectF(left, top, left + barWidth, top + barHeight)
        bgPaint.color = Color.parseColor("#DC0B111A")
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        strokePaint.color = Color.parseColor("#44FFFFFF")
        canvas.drawRoundRect(rect, corner, corner, strokePaint)

        // Home color bar
        val stripeW = 8f * scale
        accentPaint.color = match.home.colorArgb.toInt()
        canvas.drawRoundRect(
            RectF(left + 6f * scale, top + 8f * scale, left + 6f * scale + stripeW, top + barHeight - 8f * scale),
            4f * scale,
            4f * scale,
            accentPaint,
        )

        // Away color bar
        accentPaint.color = match.away.colorArgb.toInt()
        canvas.drawRoundRect(
            RectF(left + barWidth - 6f * scale - stripeW, top + 8f * scale, left + barWidth - 6f * scale, top + barHeight - 8f * scale),
            4f * scale,
            4f * scale,
            accentPaint,
        )

        val centerY = top + barHeight / 2f
        val clockBoxW = 128f * scale
        val clockLeft = left + (barWidth - clockBoxW) / 2f
        val clockRect = RectF(clockLeft, top + 6f * scale, clockLeft + clockBoxW, top + barHeight - 6f * scale)
        bgPaint.color = Color.parseColor("#FF162030")
        canvas.drawRoundRect(clockRect, 10f * scale, 10f * scale, bgPaint)

        // Period + Clock
        textBold.textSize = 15f * scale
        textBold.color = Color.parseColor("#00E676")
        textBold.textAlign = Paint.Align.CENTER
        val periodLabel = if (match.addedMinutes > 0) "${match.period.shortLabel} +${match.addedMinutes}'" else match.period.shortLabel
        canvas.drawText(periodLabel, clockRect.centerX(), clockRect.top + 18f * scale, textBold)

        textBold.textSize = 24f * scale
        textBold.color = Color.WHITE
        canvas.drawText(match.formattedClock(), clockRect.centerX(), clockRect.bottom - 10f * scale, textBold)

        // Home abbr + score
        textBold.textSize = 22f * scale
        textBold.textAlign = Paint.Align.LEFT
        canvas.drawText(match.home.abbreviation.take(3).uppercase(), left + 22f * scale, centerY + 8f * scale, textBold)

        textBold.textSize = 30f * scale
        textBold.textAlign = Paint.Align.RIGHT
        canvas.drawText(match.home.score.toString(), clockLeft - 14f * scale, centerY + 10f * scale, textBold)

        // Away score + abbr
        textBold.textSize = 30f * scale
        textBold.textAlign = Paint.Align.LEFT
        canvas.drawText(match.away.score.toString(), clockRect.right + 14f * scale, centerY + 10f * scale, textBold)

        textBold.textSize = 22f * scale
        textBold.textAlign = Paint.Align.RIGHT
        canvas.drawText(match.away.abbreviation.take(3).uppercase(), left + barWidth - 22f * scale, centerY + 8f * scale, textBold)

        // Optional Fútbol 7 fouls indicator strip
        if (overlay.showFouls) {
            val fTop = top + barHeight + 6f * scale
            textRegular.textSize = 14f * scale
            textRegular.color = Color.parseColor("#E2E8F0")
            textRegular.textAlign = Paint.Align.LEFT
            canvas.drawText("Faltas: ${match.home.fouls}", left + 12f * scale, fTop + 14f * scale, textRegular)
            textRegular.textAlign = Paint.Align.RIGHT
            canvas.drawText("Faltas: ${match.away.fouls}", left + barWidth - 12f * scale, fTop + 14f * scale, textRegular)
        }
    }

    private fun drawWatermark(text: String, margin: Float) {
        textBold.textSize = 18f * scale
        textBold.textAlign = Paint.Align.RIGHT
        val label = text.uppercase().take(20)
        val textW = textBold.measureText(label)
        val padH = 16f * scale
        val boxH = 38f * scale
        val right = width - margin
        val left = right - textW - padH * 2 - 18f * scale
        val rect = RectF(left, margin, right, margin + boxH)

        bgPaint.color = Color.parseColor("#B80B111A")
        canvas.drawRoundRect(rect, 19f * scale, 19f * scale, bgPaint)

        // Live red dot
        accentPaint.color = Color.parseColor("#FF2D55")
        canvas.drawCircle(left + 16f * scale, rect.centerY(), 5f * scale, accentPaint)

        textBold.color = Color.WHITE
        canvas.drawText(label, right - padH, rect.centerY() + 6f * scale, textBold)
    }

    private fun drawSponsor(text: String, margin: Float) {
        textRegular.textSize = 16f * scale
        textRegular.textAlign = Paint.Align.RIGHT
        val label = text.take(28)
        val textW = textRegular.measureText(label)
        val padH = 14f * scale
        val boxH = 34f * scale
        val right = width - margin
        val bottom = height - margin
        val rect = RectF(right - textW - padH * 2, bottom - boxH, right, bottom)
        bgPaint.color = Color.parseColor("#B00B111A")
        canvas.drawRoundRect(rect, 10f * scale, 10f * scale, bgPaint)
        textRegular.color = Color.parseColor("#E2E8F0")
        canvas.drawText(label, right - padH, rect.centerY() + 5f * scale, textRegular)
    }

    private fun drawLowerThird(text: String, margin: Float) {
        val barH = 40f * scale
        val bottom = height - margin
        val rect = RectF(margin, bottom - barH, margin + 540f * scale, bottom)
        bgPaint.color = Color.parseColor("#CC0D121B")
        canvas.drawRoundRect(rect, 10f * scale, 10f * scale, bgPaint)

        accentPaint.color = Color.parseColor("#00E676")
        canvas.drawRoundRect(
            RectF(rect.left, rect.top, rect.left + 6f * scale, rect.bottom),
            3f * scale,
            3f * scale,
            accentPaint,
        )

        textBold.textSize = 18f * scale
        textBold.color = Color.WHITE
        textBold.textAlign = Paint.Align.LEFT
        canvas.drawText(text.take(48), rect.left + 18f * scale, rect.centerY() + 6f * scale, textBold)
    }

    private fun drawEventBanner(title: String, subtitle: String, accentColor: Int, margin: Float) {
        val boxW = 460f * scale
        val boxH = 74f * scale
        val left = (width - boxW) / 2f
        val bottom = height - margin - 56f * scale
        val rect = RectF(left, bottom - boxH, left + boxW, bottom)

        bgPaint.color = Color.parseColor("#EB0B111A")
        canvas.drawRoundRect(rect, 16f * scale, 16f * scale, bgPaint)

        accentPaint.color = accentColor
        canvas.drawRoundRect(RectF(left, rect.top, left + 10f * scale, rect.bottom), 5f * scale, 5f * scale, accentPaint)

        textBold.textSize = 26f * scale
        textBold.color = accentColor
        textBold.textAlign = Paint.Align.LEFT
        canvas.drawText(title, left + 26f * scale, rect.top + 32f * scale, textBold)

        textRegular.textSize = 18f * scale
        textRegular.color = Color.WHITE
        textRegular.textAlign = Paint.Align.LEFT
        canvas.drawText(subtitle, left + 26f * scale, rect.bottom - 16f * scale, textRegular)
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
