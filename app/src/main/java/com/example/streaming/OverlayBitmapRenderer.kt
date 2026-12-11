package com.example.streaming

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.R
import com.example.data.LocalMediaStorage
import com.example.model.GoalBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig

/**
 * Renders the exact Champions League broadcast scoreboard (Top-Left, including the in-bar
 * Emblem + ¡GOOOL! goal celebration) and the transparent icon-only Top-Right channel watermark
 * onto an ARGB bitmap burned directly into the live YouTube RTMP stream.
 */
class OverlayBitmapRenderer(
    private val context: Context,
    private val width: Int,
    private val height: Int,
) {
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val scale = width / 1280f

    private val starballBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_starball)
    }.getOrNull()

    private val bitmapCache = mutableMapOf<String, Bitmap?>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val textBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    // Exact Champions League reference palette
    private val colStarballBlue = Color.parseColor("#FF0011BB")
    private val colDeepNavy = Color.parseColor("#FF020056")
    private val colRoyalEdge = Color.parseColor("#FF1124F0")
    private val colRoyalMid = Color.parseColor("#FF0B1CCB")
    private val colNavyFade = Color.parseColor("#FF060E78")
    private val colChevronGlow = Color.parseColor("#FF1E5EFF")
    private val colDividerGlow = Color.parseColor("#FF1868FF")
    private val colWipeMagenta = Color.parseColor("#FFCA32FA")
    private val colWipeViolet = Color.parseColor("#FF772FF8")
    private val colWipeBlue = Color.parseColor("#FF1144F0")
    private val colWipeCyan = Color.parseColor("#FF338EF7")

    @Synchronized
    fun render(match: MatchState, overlay: OverlayConfig) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val margin = 34f * scale

        if (overlay.showScoreboard) {
            drawChampionsScoreboard(match, margin)
        }
        if (overlay.showWatermark && !overlay.watermarkLogoUri.isNullOrBlank()) {
            drawTransparentWatermarkIcon(overlay.watermarkLogoUri, margin)
        }
    }

    private fun drawChampionsScoreboard(match: MatchState, margin: Float) {
        val left = margin
        val top = margin
        val h = 54f * scale
        val starW = 54f * scale
        val clockW = 114f * scale
        val gap = 15f * scale
        val stripeW = 10.5f * scale
        val teamW = 120f * scale
        val scoreW = 116f * scale

        // 1. Cobalt Blue Starball Square
        fillPaint.shader = null
        fillPaint.color = colStarballBlue
        canvas.drawRect(left, top, left + starW, top + h, fillPaint)
        starballBitmap?.let { star ->
            val pad = 7f * scale
            val dst = RectF(left + pad, top + pad, left + starW - pad, top + h - pad)
            canvas.drawBitmap(star, null, dst, bitmapPaint)
        }

        // 2. Pure White Clock Box
        val clockX = left + starW
        fillPaint.color = Color.WHITE
        canvas.drawRect(clockX, top, clockX + clockW, top + h, fillPaint)

        textRegular.textSize = 27f * scale
        textRegular.color = Color.parseColor("#FF0A0A0A")
        textRegular.textAlign = Paint.Align.CENTER
        val clockBaseline = top + h / 2f - (textRegular.descent() + textRegular.ascent()) / 2f
        canvas.drawText(match.formattedClock(), clockX + clockW / 2f, clockBaseline, textRegular)

        // 3. Main Match Bar
        val barX = clockX + clockW + gap
        val barW = stripeW + teamW + scoreW + teamW + stripeW

        fillPaint.color = colDeepNavy
        canvas.drawRect(barX, top, barX + barW, top + h, fillPaint)

        val activeGoal = match.activeGoalBanner
        if (activeGoal != null) {
            drawInBarGoal(activeGoal, barX, top, barW, h, stripeW, teamW)
        } else {
            // Left 2-tone stripe (Home)
            drawTwoToneStripe(barX, top, stripeW, h, match.home.colorArgb.toInt())

            // Home chevron panel (>)
            val homePanelX = barX + stripeW
            drawChevronTeamPanel(homePanelX, top, teamW, h, match.home.abbreviation, isLeft = true)

            // Center score zone (0 | 0)
            val scoreX = homePanelX + teamW
            val centerScoreX = scoreX + scoreW / 2f
            textRegular.textSize = 30f * scale
            textRegular.color = Color.WHITE
            textRegular.textAlign = Paint.Align.CENTER
            val scoreBaseline = top + h / 2f - (textRegular.descent() + textRegular.ascent()) / 2f
            canvas.drawText(match.home.score.toString(), centerScoreX - 24f * scale, scoreBaseline, textRegular)
            canvas.drawText(match.away.score.toString(), centerScoreX + 24f * scale, scoreBaseline, textRegular)

            // Glowing vertical blue divider
            val divW = 2.4f * scale
            val divH = 30f * scale
            val divTop = top + (h - divH) / 2f
            fillPaint.shader = LinearGradient(
                centerScoreX, divTop, centerScoreX, divTop + divH,
                intArrayOf(Color.TRANSPARENT, colDividerGlow, colDividerGlow, Color.TRANSPARENT),
                floatArrayOf(0f, 0.25f, 0.75f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(centerScoreX - divW / 2f, divTop, centerScoreX + divW / 2f, divTop + divH, fillPaint)
            fillPaint.shader = null

            // Away chevron panel (<)
            val awayPanelX = scoreX + scoreW
            drawChevronTeamPanel(awayPanelX, top, teamW, h, match.away.abbreviation, isLeft = false)

            // Right 2-tone stripe (Away)
            drawTwoToneStripe(awayPanelX + teamW, top, stripeW, h, match.away.colorArgb.toInt())
        }
    }

    private fun drawInBarGoal(
        banner: GoalBanner,
        barX: Float,
        top: Float,
        barW: Float,
        h: Float,
        stripeW: Float,
        teamW: Float,
    ) {
        // Left: Scoring team's 2-tone stripe + chevron abbreviation panel
        drawTwoToneStripe(barX, top, stripeW, h, banner.accentColorArgb.toInt())
        drawChevronTeamPanel(barX + stripeW, top, teamW, h, banner.teamAbbr, isLeft = true)

        // Right: Navy -> Royal Blue gradient + Team Emblem + ¡GOOOL!
        val rightX = barX + stripeW + teamW
        val rightW = barW - stripeW - teamW
        fillPaint.shader = LinearGradient(
            rightX, top, rightX + rightW, top,
            intArrayOf(colDeepNavy, colDeepNavy, colNavyFade, colRoyalEdge),
            floatArrayOf(0f, 0.25f, 0.65f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(rightX, top, rightX + rightW, top + h, fillPaint)
        fillPaint.shader = null

        val emblemSize = 42f * scale
        val emblemLeft = rightX + 10f * scale
        val emblemTop = top + (h - emblemSize) / 2f
        val emblemBitmap = loadCachedLocalBitmap(banner.teamLogoUri)
        if (emblemBitmap != null) {
            drawBitmapFit(emblemBitmap, RectF(emblemLeft, emblemTop, emblemLeft + emblemSize, emblemTop + emblemSize))
        } else {
            fillPaint.color = banner.accentColorArgb.toInt()
            canvas.drawRoundRect(
                RectF(emblemLeft + 2f * scale, emblemTop + 2f * scale, emblemLeft + emblemSize - 2f * scale, emblemTop + emblemSize - 2f * scale),
                8f * scale,
                8f * scale,
                fillPaint,
            )
            textBold.textSize = 14f * scale
            textBold.color = Color.WHITE
            textBold.textAlign = Paint.Align.CENTER
            val sb = emblemTop + emblemSize / 2f - (textBold.descent() + textBold.ascent()) / 2f
            canvas.drawText(banner.teamAbbr.take(3).uppercase(), emblemLeft + emblemSize / 2f, sb, textBold)
        }

        // ¡GOOOL! label centered in remaining width
        textBold.textSize = 28f * scale
        textBold.color = Color.WHITE
        textBold.textAlign = Paint.Align.CENTER
        val textCenterX = emblemLeft + emblemSize + (rightX + rightW - (emblemLeft + emblemSize)) / 2f
        val goalBaseline = top + h / 2f - (textBold.descent() + textBold.ascent()) / 2f
        canvas.drawText("¡GOOOL!", textCenterX, goalBaseline, textBold)

        // Glowing magenta -> violet -> blue -> cyan bottom line across entire match bar
        val glowH = 3.2f * scale
        fillPaint.shader = LinearGradient(
            barX, top + h - glowH, barX + barW, top + h - glowH,
            intArrayOf(colWipeMagenta, colWipeViolet, colWipeBlue, colWipeCyan),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(barX, top + h - glowH, barX + barW, top + h, fillPaint)
        fillPaint.shader = null
    }

    private fun drawTwoToneStripe(x: Float, y: Float, w: Float, h: Float, primaryColor: Int) {
        fillPaint.shader = null
        fillPaint.color = primaryColor
        canvas.drawRect(x, y, x + w, y + h / 2f, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawRect(x, y + h / 2f, x + w, y + h, fillPaint)
    }

    private fun drawChevronTeamPanel(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        abbr: String,
        isLeft: Boolean,
    ) {
        val tipDepth = h * 0.32f
        val fillPath = Path().apply {
            if (isLeft) {
                moveTo(x, y)
                lineTo(x + w - tipDepth, y)
                lineTo(x + w, y + h / 2f)
                lineTo(x + w - tipDepth, y + h)
                lineTo(x, y + h)
                close()
            } else {
                moveTo(x + w, y)
                lineTo(x + tipDepth, y)
                lineTo(x, y + h / 2f)
                lineTo(x + tipDepth, y + h)
                lineTo(x + w, y + h)
                close()
            }
        }
        fillPaint.shader = if (isLeft) {
            LinearGradient(
                x, y, x + w, y,
                intArrayOf(colRoyalEdge, colRoyalMid, colNavyFade, colDeepNavy),
                null,
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                x, y, x + w, y,
                intArrayOf(colDeepNavy, colNavyFade, colRoyalMid, colRoyalEdge),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(fillPath, fillPaint)
        fillPaint.shader = null

        val chevronPath = Path().apply {
            if (isLeft) {
                moveTo(x + w - tipDepth - 1f, y)
                lineTo(x + w - 1f, y + h / 2f)
                lineTo(x + w - tipDepth - 1f, y + h)
            } else {
                moveTo(x + tipDepth + 1f, y)
                lineTo(x + 1f, y + h / 2f)
                lineTo(x + tipDepth + 1f, y + h)
            }
        }
        strokePaint.color = Color.argb(115, 30, 94, 255)
        strokePaint.strokeWidth = 4.5f * scale
        canvas.drawPath(chevronPath, strokePaint)

        strokePaint.color = colChevronGlow
        strokePaint.strokeWidth = 2.0f * scale
        canvas.drawPath(chevronPath, strokePaint)

        textRegular.textSize = 25f * scale
        textRegular.color = Color.WHITE
        textRegular.textAlign = Paint.Align.CENTER
        val textCenterX = if (isLeft) x + (w - tipDepth * 0.55f) / 2f else x + tipDepth * 0.55f + (w - tipDepth * 0.55f) / 2f
        val baseline = y + h / 2f - (textRegular.descent() + textRegular.ascent()) / 2f
        canvas.drawText(abbr.take(3).uppercase(), textCenterX, baseline, textRegular)
    }

    private fun drawTransparentWatermarkIcon(logoUri: String, margin: Float) {
        val logoBitmap = loadCachedLocalBitmap(logoUri) ?: return
        val maxSize = 68f * scale
        val right = width - margin
        val top = margin
        drawBitmapFit(logoBitmap, RectF(right - maxSize, top, right, top + maxSize))
    }

    private fun drawBitmapFit(bmp: Bitmap, bounds: RectF) {
        val bw = bmp.width.toFloat().coerceAtLeast(1f)
        val bh = bmp.height.toFloat().coerceAtLeast(1f)
        val ratio = minOf(bounds.width() / bw, bounds.height() / bh)
        val drawW = bw * ratio
        val drawH = bh * ratio
        val left = bounds.centerX() - drawW / 2f
        val top = bounds.centerY() - drawH / 2f
        canvas.drawBitmap(
            bmp,
            Rect(0, 0, bmp.width, bmp.height),
            RectF(left, top, left + drawW, top + drawH),
            bitmapPaint,
        )
    }

    private fun loadCachedLocalBitmap(uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        if (bitmapCache.containsKey(uriString)) {
            return bitmapCache[uriString]?.takeIf { !it.isRecycled }
        }
        val file = LocalMediaStorage.resolveExistingFile(uriString)
        val decoded = file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
        bitmapCache[uriString] = decoded
        return decoded
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
        starballBitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmapCache.values.forEach { bmp ->
            bmp?.takeIf { !it.isRecycled }?.recycle()
        }
        bitmapCache.clear()
    }
}
