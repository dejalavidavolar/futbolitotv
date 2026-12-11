package com.example.streaming

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.GoalBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardStyle

/**
 * Renders the 6 broadcast TV scoreboard styles (always Top-Left), Top-Right channel watermark,
 * and automatic Centered Goal Banner onto a reusable ARGB bitmap burned into the YouTube RTMP stream.
 */
class OverlayBitmapRenderer(
    private val width: Int,
    private val height: Int,
) {
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val scale = width / 1280f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * scale
    }
    private val textBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    @Synchronized
    fun render(match: MatchState, overlay: OverlayConfig) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val margin = 36f * scale

        if (overlay.showScoreboard) {
            drawScoreboard(match, overlay.style, margin)
        }
        if (overlay.showWatermark && overlay.watermarkText.isNotBlank()) {
            drawWatermark(overlay.watermarkText, margin)
        }
        match.activeGoalBanner?.let { banner ->
            drawCenteredGoalBanner(banner)
        }
    }

    private fun drawScoreboard(match: MatchState, style: ScoreboardStyle, margin: Float) {
        val left = margin
        val top = margin
        val h = 54f * scale
        val teamW = 104f * scale
        val scoreW = 94f * scale
        val clockW = 96f * scale
        val totalW = teamW * 2 + scoreW + clockW

        val (bgColor, teamTextColor, scoreBg, scoreTextColor, clockBg, clockTextColor, clockOnLeft, corner) =
            when (style) {
                ScoreboardStyle.TNT_SPORTS -> StylePalette(
                    bg = Color.parseColor("#EC0A1022"),
                    teamText = Color.WHITE,
                    scoreBg = Color.parseColor("#FF162040"),
                    scoreText = Color.parseColor("#FF00E5FF"),
                    clockBg = Color.parseColor("#FFF1F5F9"),
                    clockText = Color.parseColor("#FF0A1022"),
                    clockOnLeft = false,
                    corner = 10f * scale,
                )
                ScoreboardStyle.ESPN -> StylePalette(
                    bg = Color.parseColor("#F015171C"),
                    teamText = Color.WHITE,
                    scoreBg = Color.parseColor("#FF282C34"),
                    scoreText = Color.WHITE,
                    clockBg = Color.parseColor("#FFD61920"),
                    clockText = Color.WHITE,
                    clockOnLeft = false,
                    corner = 4f * scale,
                )
                ScoreboardStyle.FOX_SPORTS -> StylePalette(
                    bg = Color.parseColor("#F2081B36"),
                    teamText = Color.WHITE,
                    scoreBg = Color.parseColor("#FF020710"),
                    scoreText = Color.WHITE,
                    clockBg = Color.parseColor("#FF041022"),
                    clockText = Color.parseColor("#FFFFC300"),
                    clockOnLeft = true,
                    corner = 5f * scale,
                )
                ScoreboardStyle.LALIGA -> StylePalette(
                    bg = Color.parseColor("#FAFFFFFF"),
                    teamText = Color.parseColor("#FF141418"),
                    scoreBg = Color.parseColor("#FF18181D"),
                    scoreText = Color.WHITE,
                    clockBg = Color.parseColor("#FFFF4B44"),
                    clockText = Color.WHITE,
                    clockOnLeft = true,
                    corner = 8f * scale,
                )
                ScoreboardStyle.PREMIER_LEAGUE -> StylePalette(
                    bg = Color.parseColor("#FAFFFFFF"),
                    teamText = Color.parseColor("#FF37003C"),
                    scoreBg = Color.parseColor("#FF37003C"),
                    scoreText = Color.WHITE,
                    clockBg = Color.parseColor("#FF00FF85"),
                    clockText = Color.parseColor("#FF37003C"),
                    clockOnLeft = false,
                    corner = 8f * scale,
                )
                ScoreboardStyle.SERIE_A -> StylePalette(
                    bg = Color.parseColor("#F0003899"),
                    teamText = Color.WHITE,
                    scoreBg = Color.WHITE,
                    scoreText = Color.parseColor("#FF002B7F"),
                    clockBg = Color.parseColor("#FF071633"),
                    clockText = Color.parseColor("#FF38BDF8"),
                    clockOnLeft = false,
                    corner = 8f * scale,
                )
            }

        // Base bar
        val fullRect = RectF(left, top, left + totalW, top + h)
        fillPaint.shader = if (style == ScoreboardStyle.SERIE_A) {
            LinearGradient(
                left, top, left + totalW, top,
                intArrayOf(Color.parseColor("#F0002B7F"), Color.parseColor("#F00050C8"), Color.parseColor("#F0002B7F")),
                null,
                Shader.TileMode.CLAMP,
            )
        } else {
            null
        }
        fillPaint.color = bgColor
        canvas.drawRoundRect(fullRect, corner, corner, fillPaint)
        fillPaint.shader = null

        val clockX = if (clockOnLeft) left else left + teamW * 2 + scoreW
        val teamsStartX = if (clockOnLeft) left + clockW else left
        val scoreX = teamsStartX + teamW
        val awayX = scoreX + scoreW

        // Clock plate
        fillPaint.color = clockBg
        canvas.drawRoundRect(RectF(clockX, top, clockX + clockW, top + h), corner, corner, fillPaint)

        // Score plate
        fillPaint.color = scoreBg
        canvas.drawRect(RectF(scoreX, top, scoreX + scoreW, top + h), fillPaint)

        // Team jersey color bars
        val barW = 7f * scale
        fillPaint.color = match.home.colorArgb.toInt()
        canvas.drawRect(RectF(teamsStartX + 6f * scale, top + 10f * scale, teamsStartX + 6f * scale + barW, top + h - 10f * scale), fillPaint)

        fillPaint.color = match.away.colorArgb.toInt()
        canvas.drawRect(RectF(awayX + teamW - 6f * scale - barW, top + 10f * scale, awayX + teamW - 6f * scale, top + h - 10f * scale), fillPaint)

        // Fox Sports gold underline
        if (style == ScoreboardStyle.FOX_SPORTS) {
            fillPaint.color = Color.parseColor("#FFFFB703")
            canvas.drawRect(RectF(left, top + h - 4f * scale, left + totalW, top + h), fillPaint)
        }

        val textMidY = top + h / 2f + 8f * scale

        // Clock digits
        textBold.textSize = 20f * scale
        textBold.color = clockTextColor
        textBold.textAlign = Paint.Align.CENTER
        canvas.drawText(match.formattedClock(), clockX + clockW / 2f, textMidY - 1f * scale, textBold)

        // Home & Away abbreviations
        textBold.textSize = 22f * scale
        textBold.color = teamTextColor
        textBold.textAlign = Paint.Align.CENTER
        canvas.drawText(match.home.abbreviation.take(3).uppercase(), teamsStartX + teamW / 2f + 5f * scale, textMidY, textBold)
        canvas.drawText(match.away.abbreviation.take(3).uppercase(), awayX + teamW / 2f - 5f * scale, textMidY, textBold)

        // Scoreline
        textBold.textSize = 27f * scale
        textBold.color = scoreTextColor
        textBold.textAlign = Paint.Align.CENTER
        canvas.drawText("${match.home.score} - ${match.away.score}", scoreX + scoreW / 2f, textMidY + 2f * scale, textBold)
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

        fillPaint.color = Color.parseColor("#B80B111A")
        canvas.drawRoundRect(rect, 19f * scale, 19f * scale, fillPaint)

        fillPaint.color = Color.parseColor("#FFFF2D55")
        canvas.drawCircle(left + 16f * scale, rect.centerY(), 5f * scale, fillPaint)

        textBold.color = Color.WHITE
        canvas.drawText(label, right - padH, rect.centerY() + 6f * scale, textBold)
    }

    private fun drawCenteredGoalBanner(banner: GoalBanner) {
        val boxW = 480f * scale
        val boxH = 176f * scale
        val left = (width - boxW) / 2f
        val top = (height - boxH) / 2f
        val rect = RectF(left, top, left + boxW, top + boxH)
        val accent = banner.accentColorArgb.toInt()

        fillPaint.color = Color.parseColor("#EB070A0F")
        canvas.drawRoundRect(rect, 24f * scale, 24f * scale, fillPaint)

        strokePaint.color = accent
        strokePaint.strokeWidth = 3f * scale
        canvas.drawRoundRect(rect, 24f * scale, 24f * scale, strokePaint)

        // Top team accent bar
        fillPaint.color = accent
        canvas.drawRoundRect(
            RectF(rect.centerX() - 46f * scale, top + 16f * scale, rect.centerX() + 46f * scale, top + 22f * scale),
            3f * scale,
            3f * scale,
            fillPaint,
        )

        textBold.textAlign = Paint.Align.CENTER
        textBold.textSize = 52f * scale
        textBold.color = accent
        canvas.drawText("¡GOOOOL!", rect.centerX(), top + 82f * scale, textBold)

        textBold.textSize = 28f * scale
        textBold.color = Color.WHITE
        canvas.drawText(banner.teamName.uppercase().take(24), rect.centerX(), top + 122f * scale, textBold)

        textBold.textSize = 22f * scale
        textBold.color = Color.parseColor("#E2E8F0")
        canvas.drawText(banner.scoreLine, rect.centerX(), top + 156f * scale, textBold)
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    private data class StylePalette(
        val bg: Int,
        val teamText: Int,
        val scoreBg: Int,
        val scoreText: Int,
        val clockBg: Int,
        val clockText: Int,
        val clockOnLeft: Boolean,
        val corner: Float,
    )
}
