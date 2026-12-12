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
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.LocalMediaStorage
import com.example.model.GoalBanner
import com.example.model.GraphicsPack
import com.example.model.MatchIntroBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.TeamInfo

/**
 * Renders the selected broadcast GraphicsPack ("Champions") onto an ARGB bitmap burned directly
 * into the live RTMP stream and local MP4 backup:
 * - Exact 2024-26 UEFA Champions League scoreboard (Top-Left, with 2-color team stripes & italic GOOOL bar)
 * - Exact semi-transparent italic ESPN broadcast wordmark (Top-Right)
 * - Official 5-second centered Champions League Match Intro Card
 * - Airy flush bottom-right REPETICIÓN badge during instant goal replays
 */
class OverlayBitmapRenderer(
    private val context: Context,
    private val width: Int,
    private val height: Int,
) {
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val baseScale = width / 1280f

    private val starballBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_starball)
    }.getOrNull()

    private val espnLogoBitmap: Bitmap? = runCatching {
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_espn_logo) ?: return@runCatching null
        val targetW = (224 * 2)
        val targetH = (56 * 2)
        Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { bmp ->
            val c = Canvas(bmp)
            drawable.setBounds(0, 0, targetW, targetH)
            drawable.draw(c)
        }
    }.getOrNull()

    private val introBgLazy = lazy {
        runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.img_ucl_match_intro_bg)
        }.getOrNull()
    }
    private val introBgBitmap: Bitmap? get() = introBgLazy.value

    private val uclFullLogoLazy = lazy {
        runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_full_logo)
        }.getOrNull()
    }
    private val uclFullLogoBitmap: Bitmap? get() = uclFullLogoLazy.value

    private val bitmapCache = mutableMapOf<String, Bitmap?>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val espnWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 178 // ~70% crisp broadcast translucency matching reference clips
    }
    private val espnShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 72
        colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textMedium = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val textBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val textGooolItalic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSkewX = -0.26f
        textScaleX = 0.80f
    }

    // Exact 2024-26 UEFA Champions League reference palette
    private val colStarballRoyal = Color.parseColor("#FF0A24EE")
    private val colClockText = Color.parseColor("#FF141928")
    private val colScoreCenterNavy = Color.parseColor("#FF030564")
    private val colTeamOuterRoyal = Color.parseColor("#FF0815CF")
    private val colTeamMidRoyal = Color.parseColor("#FF060FB5")
    private val colTeamInnerNavy = Color.parseColor("#FF040885")
    private val colGoalBarOuterBlue = Color.parseColor("#FF0610BD")
    private val colGoalBarCenterBlue = Color.parseColor("#FF0B22E8")

    @Synchronized
    fun render(match: MatchState, overlay: OverlayConfig) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val margin = 32f * baseScale

        when (overlay.graphicsPack) {
            GraphicsPack.CHAMPIONS -> {
                if (overlay.showScoreboard) {
                    // Fixed official Champions broadcast scale proportional to stream resolution (720p/1080p)
                    drawChampionsScoreboard(match, margin, baseScale * 0.70f)
                }
                drawEspnBroadcastLogo(margin)
                match.activeMatchIntro?.let { intro ->
                    drawChampionsMatchIntroCard(intro, match.home, match.away)
                }
                if (match.isReplayActive) {
                    drawReplayCornerBadge()
                }
            }
        }
    }

    private fun drawEspnBroadcastLogo(margin: Float) {
        val logo = espnLogoBitmap ?: return
        val logoH = 26f * baseScale
        val logoW = logoH * 4.0f
        val left = width - margin - logoW - 4f * baseScale
        val top = margin + 4f * baseScale
        val shadowOffset = 1.6f * baseScale
        val src = Rect(0, 0, logo.width, logo.height)

        canvas.drawBitmap(
            logo,
            src,
            RectF(left + shadowOffset, top + shadowOffset, left + logoW + shadowOffset, top + logoH + shadowOffset),
            espnShadowPaint,
        )
        canvas.drawBitmap(
            logo,
            src,
            RectF(left, top, left + logoW, top + logoH),
            espnWhitePaint,
        )
    }

    private fun drawReplayCornerBadge() {
        val badgeW = 178f * baseScale
        val badgeH = 34f * baseScale
        val slant = 12f * baseScale
        val left = width - badgeW
        val bottom = height - 22f * baseScale
        val top = bottom - badgeH

        val badgePath = Path().apply {
            moveTo(left + slant, top)
            lineTo(width.toFloat(), top)
            lineTo(width.toFloat(), bottom)
            lineTo(left, bottom)
            close()
        }

        // Light airy royal-cobalt frosted glass fill (~46% opacity)
        fillPaint.shader = LinearGradient(
            left, top, width.toFloat(), bottom,
            intArrayOf(
                Color.parseColor("#74040C6B"),
                Color.parseColor("#7A0918A8"),
                Color.parseColor("#7206128A"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(badgePath, fillPaint)
        fillPaint.shader = null

        // Delicate translucent neon-lime -> cyan crystal hairline
        val borderPath = Path().apply {
            moveTo(width.toFloat(), top + 1f * baseScale)
            lineTo(left + slant, top + 1f * baseScale)
            lineTo(left + 1f * baseScale, bottom - 1f * baseScale)
            lineTo(width.toFloat(), bottom - 1f * baseScale)
        }
        strokePaint.shader = LinearGradient(
            left, top, width.toFloat(), top,
            intArrayOf(
                Color.parseColor("#AD7AF53B"),
                Color.parseColor("#992CC8FF"),
                Color.parseColor("#8C1A58FF"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        strokePaint.strokeWidth = 1.5f * baseScale
        canvas.drawPath(borderPath, strokePaint)
        strokePaint.shader = null

        // Subtle miniature 5-pointed star outline
        val starCx = left + slant + 14f * baseScale
        val starCy = top + badgeH / 2f
        val rOuter = 7.5f * baseScale
        val rInner = rOuter * 0.45f
        val starPath = Path().apply {
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) rOuter else rInner
                val angle = Math.toRadians(-90.0 + i * 36.0)
                val px = starCx + (kotlin.math.cos(angle) * r).toFloat()
                val py = starCy + (kotlin.math.sin(angle) * r).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        fillPaint.color = Color.parseColor("#577AF53B")
        canvas.drawPath(starPath, fillPaint)
        strokePaint.color = Color.parseColor("#D6FFFFFF")
        strokePaint.strokeWidth = 1.2f * baseScale
        canvas.drawPath(starPath, strokePaint)

        // Subtle, clean white REPETICIÓN lettering
        textMedium.color = Color.parseColor("#E0FFFFFF")
        textMedium.textSize = 15f * baseScale
        textMedium.letterSpacing = 0.09f
        textMedium.textAlign = Paint.Align.LEFT
        val baseline = top + badgeH / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
        canvas.drawText("REPETICIÓN", starCx + rOuter + 9f * baseScale, baseline, textMedium)
        textMedium.letterSpacing = 0f
    }

    private fun drawChampionsMatchIntroCard(
        intro: MatchIntroBanner,
        home: TeamInfo,
        away: TeamInfo,
    ) {
        val cardH = height * 0.78f
        val cardW = minOf(width * 0.68f, cardH * 1.48f)
        val left = (width - cardW) / 2f
        val top = (height - cardH) / 2f
        val cardRect = RectF(left, top, left + cardW, top + cardH)

        introBgBitmap?.let { bg ->
            canvas.drawBitmap(bg, Rect(0, 0, bg.width, bg.height), cardRect, bitmapPaint)
        } ?: run {
            fillPaint.shader = null
            fillPaint.color = colStarballRoyal
            canvas.drawRect(cardRect, fillPaint)
        }

        uclFullLogoBitmap?.let { logo ->
            val logoH = cardH * 0.275f
            val logoW = logoH * (logo.width.toFloat() / logo.height.toFloat().coerceAtLeast(1f))
            val logoLeft = left + (cardW - logoW) / 2f
            val logoTop = top + cardH * 0.085f
            canvas.drawBitmap(
                logo,
                Rect(0, 0, logo.width, logo.height),
                RectF(logoLeft, logoTop, logoLeft + logoW, logoTop + logoH),
                bitmapPaint,
            )
        }

        val crestSize = cardH * 0.365f
        val crestTop = top + cardH * 0.21f
        val homeCenterX = left + cardW * 0.285f
        val awayCenterX = left + cardW * 0.715f

        drawIntroTeamCrest(home, homeCenterX, crestTop + crestSize / 2f, crestSize)
        drawIntroTeamCrest(away, awayCenterX, crestTop + crestSize / 2f, crestSize)

        val nameY = crestTop + crestSize + cardH * 0.095f
        textMedium.color = Color.WHITE
        textMedium.textSize = cardH * 0.056f
        textMedium.textAlign = Paint.Align.CENTER
        canvas.drawText(home.name.take(24), homeCenterX, nameY, textMedium)
        canvas.drawText(away.name.take(24), awayCenterX, nameY, textMedium)

        if (intro.stadiumName.isNotBlank()) {
            val stadiumY = top + cardH * 0.875f
            textMedium.textSize = cardH * 0.050f
            canvas.drawText(intro.stadiumName.take(36), left + cardW / 2f, stadiumY, textMedium)
        }
    }

    private fun drawIntroTeamCrest(
        team: TeamInfo,
        cx: Float,
        cy: Float,
        size: Float,
    ) {
        val bmp = loadCachedLocalBitmap(team.logoUri)
        if (bmp != null) {
            drawBitmapFit(bmp, RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f))
        } else {
            val r = size * 0.46f
            fillPaint.shader = LinearGradient(
                cx, cy - r, cx, cy + r,
                intArrayOf(team.colorArgb.toInt(), team.secondaryColorArgb.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, r, fillPaint)
            fillPaint.shader = null

            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = size * 0.03f
            canvas.drawCircle(cx, cy, r, strokePaint)

            fillPaint.color = colScoreCenterNavy
            canvas.drawCircle(cx, cy, r * 0.72f, fillPaint)

            textBold.color = Color.WHITE
            textBold.textSize = size * 0.24f
            textBold.textAlign = Paint.Align.CENTER
            val baseY = cy - (textBold.descent() + textBold.ascent()) / 2f
            canvas.drawText(team.abbreviation.take(3).uppercase(), cx, baseY, textBold)
        }
    }

    private fun drawChampionsScoreboard(match: MatchState, margin: Float, s: Float) {
        val left = margin
        val top = margin
        val h = 50f * s
        val starW = 50f * s
        val clockW = 108f * s
        val gap = 7.5f * s
        val stripeW = 7.8f * s
        val teamW = 106f * s
        val scoreW = 100f * s

        // 1. Vibrant Electric Royal-Blue Starball Square
        fillPaint.shader = null
        fillPaint.color = colStarballRoyal
        canvas.drawRect(left, top, left + starW, top + h, fillPaint)
        starballBitmap?.let { star ->
            val pad = 7f * s
            val dst = RectF(left + pad, top + pad, left + starW - pad, top + h - pad)
            canvas.drawBitmap(star, null, dst, bitmapPaint)
        }

        // 2. Pure White Clock Box
        val clockX = left + starW
        fillPaint.color = Color.WHITE
        canvas.drawRect(clockX, top, clockX + clockW, top + h, fillPaint)

        textMedium.textSize = 25.5f * s
        textMedium.color = colClockText
        textMedium.textAlign = Paint.Align.CENTER
        val clockBaseline = top + h / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
        canvas.drawText(match.formattedClock(), clockX + clockW / 2f, clockBaseline, textMedium)

        // 3. Main Match Bar
        val barX = clockX + clockW + gap
        val barW = stripeW + teamW + scoreW + teamW + stripeW

        fillPaint.color = colScoreCenterNavy
        canvas.drawRect(barX, top, barX + barW, top + h, fillPaint)

        val activeGoal = match.activeGoalBanner
        if (activeGoal != null) {
            drawExactUclGooolBar(barX, top, barW, h, s)
        } else {
            drawTwoToneStripe(barX, top, stripeW, h, match.home.colorArgb.toInt(), match.home.secondaryColorArgb.toInt())

            val homePanelX = barX + stripeW
            drawTeamPanel(homePanelX, top, teamW, h, match.home.abbreviation, isLeft = true, s = s)

            // Clean solid deep-navy center score zone (NO vertical divider line between scores!)
            val scoreX = homePanelX + teamW
            val centerScoreX = scoreX + scoreW / 2f
            textMedium.textSize = 28f * s
            textMedium.color = Color.WHITE
            textMedium.textAlign = Paint.Align.CENTER
            val scoreBaseline = top + h / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
            canvas.drawText(match.home.score.toString(), centerScoreX - 24f * s, scoreBaseline, textMedium)
            canvas.drawText(match.away.score.toString(), centerScoreX + 24f * s, scoreBaseline, textMedium)

            val awayPanelX = scoreX + scoreW
            drawTeamPanel(awayPanelX, top, teamW, h, match.away.abbreviation, isLeft = false, s = s)

            drawTwoToneStripe(awayPanelX + teamW, top, stripeW, h, match.away.colorArgb.toInt(), match.away.secondaryColorArgb.toInt())
        }
    }

    /**
     * Exact royal-blue bar with bold condensed italicized white "GOOOL" matching the live overlay.
     */
    private fun drawExactUclGooolBar(
        barX: Float,
        top: Float,
        barW: Float,
        h: Float,
        s: Float,
    ) {
        fillPaint.shader = LinearGradient(
            barX, top, barX + barW, top,
            intArrayOf(colGoalBarOuterBlue, colGoalBarCenterBlue, colGoalBarOuterBlue),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(barX, top, barX + barW, top + h, fillPaint)
        fillPaint.shader = null

        textGooolItalic.textSize = 34f * s
        val baseline = top + h / 2f - (textGooolItalic.descent() + textGooolItalic.ascent()) / 2f
        canvas.drawText("GOOOL", barX + barW / 2f, baseline, textGooolItalic)
    }

    private fun drawTwoToneStripe(x: Float, y: Float, w: Float, h: Float, topColor: Int, bottomColor: Int) {
        fillPaint.shader = null
        fillPaint.color = topColor
        canvas.drawRect(x, y, x + w, y + h / 2f, fillPaint)
        fillPaint.color = bottomColor
        canvas.drawRect(x, y + h / 2f, x + w, y + h, fillPaint)
    }

    private fun drawTeamPanel(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        abbr: String,
        isLeft: Boolean,
        s: Float,
    ) {
        val curveDepth = h * 0.24f
        val fillPath = Path().apply {
            if (isLeft) {
                moveTo(x, y)
                lineTo(x + w - curveDepth, y)
                quadTo(x + w + curveDepth * 0.35f, y + h / 2f, x + w - curveDepth, y + h)
                lineTo(x, y + h)
                close()
            } else {
                moveTo(x + w, y)
                lineTo(x + curveDepth, y)
                quadTo(x - curveDepth * 0.35f, y + h / 2f, x + curveDepth, y + h)
                lineTo(x + w, y + h)
                close()
            }
        }
        fillPaint.shader = if (isLeft) {
            LinearGradient(
                x, y, x + w, y,
                intArrayOf(colTeamOuterRoyal, colTeamMidRoyal, colTeamInnerNavy),
                null,
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                x, y, x + w, y,
                intArrayOf(colTeamInnerNavy, colTeamMidRoyal, colTeamOuterRoyal),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(fillPath, fillPaint)
        fillPaint.shader = null

        textMedium.textSize = 24.5f * s
        textMedium.color = Color.WHITE
        textMedium.textAlign = Paint.Align.CENTER
        val textCenterX = if (isLeft) x + (w - curveDepth * 0.45f) / 2f else x + curveDepth * 0.45f + (w - curveDepth * 0.45f) / 2f
        val baseline = y + h / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
        canvas.drawText(abbr.take(3).uppercase(), textCenterX, baseline, textMedium)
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
        espnLogoBitmap?.takeIf { !it.isRecycled }?.recycle()
        if (introBgLazy.isInitialized()) {
            introBgLazy.value?.takeIf { !it.isRecycled }?.recycle()
        }
        if (uclFullLogoLazy.isInitialized()) {
            uclFullLogoLazy.value?.takeIf { !it.isRecycled }?.recycle()
        }
        bitmapCache.values.forEach { bmp ->
            bmp?.takeIf { !it.isRecycled }?.recycle()
        }
        bitmapCache.clear()
    }
}
