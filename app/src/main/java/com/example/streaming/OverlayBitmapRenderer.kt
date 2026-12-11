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
import com.example.model.MatchIntroBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.TeamInfo

/**
 * Renders the configurable-size Champions League scoreboard (Top-Left, with 2-color team stripes
 * and in-bar Emblem + ¡GOOOL! goal celebration), the configurable-size transparent icon-only
 * Top-Right channel watermark, and the 5-second centered Champions League Match Intro Card
 * onto an ARGB bitmap burned directly into the live YouTube RTMP stream.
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

    private val introBgBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.img_ucl_match_intro_bg)
    }.getOrNull()

    private val uclFullLogoBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_full_logo)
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
        val margin = 34f * baseScale

        if (overlay.showScoreboard) {
            drawChampionsScoreboard(match, margin, baseScale * overlay.scoreboardScale.coerceIn(0.50f, 1.50f))
        }
        if (overlay.showWatermark && !overlay.watermarkLogoUri.isNullOrBlank()) {
            drawTransparentWatermarkIcon(
                logoUri = overlay.watermarkLogoUri,
                margin = margin,
                watermarkSizeDp = overlay.watermarkSizeDp,
                offsetX = overlay.watermarkOffsetX,
                offsetY = overlay.watermarkOffsetY,
            )
        }
        match.activeMatchIntro?.let { intro ->
            drawChampionsMatchIntroCard(intro, match.home, match.away)
        }
        if (match.isReplayActive) {
            drawReplayCornerBadge()
        }
    }

    private fun drawReplayCornerBadge() {
        val badgeW = 228f * baseScale
        val badgeH = 48f * baseScale
        val slant = 18f * baseScale
        val left = width - badgeW
        val bottom = height - 26f * baseScale
        val top = bottom - badgeH

        val badgePath = Path().apply {
            moveTo(left + slant, top)
            lineTo(width.toFloat(), top)
            lineTo(width.toFloat(), bottom)
            lineTo(left, bottom)
            close()
        }

        // 1. Translucent cosmic-glass fill matching the holographic cyan -> violet -> magenta Starball
        fillPaint.shader = LinearGradient(
            left, top, width.toFloat(), bottom,
            intArrayOf(
                Color.parseColor("#CC112A6E"),
                Color.parseColor("#D835208A"),
                Color.parseColor("#D66224AA"),
                Color.parseColor("#CC8A26B8"),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(badgePath, fillPaint)
        fillPaint.shader = null

        // 2. Luminous cyan -> violet -> magenta crystal border
        val borderPath = Path().apply {
            moveTo(width.toFloat(), top + 1.5f * baseScale)
            lineTo(left + slant, top + 1.5f * baseScale)
            lineTo(left + 1.5f * baseScale, bottom - 1.5f * baseScale)
            lineTo(width.toFloat(), bottom - 1.5f * baseScale)
        }
        strokePaint.shader = LinearGradient(
            left, top, width.toFloat(), top,
            intArrayOf(
                Color.parseColor("#FF43E6F4"),
                Color.parseColor("#FF3E94F7"),
                Color.parseColor("#FF8348DB"),
                Color.parseColor("#FFE856FA"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        strokePaint.strokeWidth = 2.4f * baseScale
        canvas.drawPath(borderPath, strokePaint)
        strokePaint.shader = null

        // 3. Miniature holographic 5-pointed star emblem on the left
        val starCx = left + slant + 20f * baseScale
        val starCy = top + badgeH / 2f
        val rOuter = 11f * baseScale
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
        fillPaint.shader = LinearGradient(
            starCx - rOuter, starCy - rOuter, starCx + rOuter, starCy + rOuter,
            intArrayOf(Color.parseColor("#FF43E6F4"), Color.parseColor("#FF8348DB"), Color.parseColor("#FFE856FA")),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(starPath, fillPaint)
        fillPaint.shader = null
        strokePaint.color = Color.parseColor("#EBDFF6FF")
        strokePaint.strokeWidth = 1.5f * baseScale
        canvas.drawPath(starPath, strokePaint)

        // 4. Crisp white bold tracked-out REPETICIÓN lettering
        textBold.color = Color.WHITE
        textBold.textSize = 19.5f * baseScale
        textBold.letterSpacing = 0.10f
        textBold.textAlign = Paint.Align.LEFT
        val baseline = top + badgeH / 2f - (textBold.descent() + textBold.ascent()) / 2f
        canvas.drawText("REPETICIÓN", starCx + rOuter + 12f * baseScale, baseline, textBold)
        textBold.letterSpacing = 0f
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

        // 1. Royal Cobalt Faceted Starball Backdrop
        introBgBitmap?.let { bg ->
            canvas.drawBitmap(bg, Rect(0, 0, bg.width, bg.height), cardRect, bitmapPaint)
        } ?: run {
            fillPaint.shader = null
            fillPaint.color = colStarballBlue
            canvas.drawRect(cardRect, fillPaint)
        }

        // 2. Top-Center UEFA Champions League Stacked Logo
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

        // 3. Side-by-Side Home & Away Large Crests + Team Names
        val crestSize = cardH * 0.365f
        val crestTop = top + cardH * 0.21f
        val homeCenterX = left + cardW * 0.285f
        val awayCenterX = left + cardW * 0.715f

        drawIntroTeamCrest(home, homeCenterX, crestTop + crestSize / 2f, crestSize)
        drawIntroTeamCrest(away, awayCenterX, crestTop + crestSize / 2f, crestSize)

        val nameY = crestTop + crestSize + cardH * 0.095f
        textRegular.color = Color.WHITE
        textRegular.textSize = cardH * 0.056f
        textRegular.textAlign = Paint.Align.CENTER
        canvas.drawText(home.name.take(24), homeCenterX, nameY, textRegular)
        canvas.drawText(away.name.take(24), awayCenterX, nameY, textRegular)

        // 4. Bottom-Center Stadium Name
        if (intro.stadiumName.isNotBlank()) {
            val stadiumY = top + cardH * 0.875f
            textRegular.textSize = cardH * 0.050f
            canvas.drawText(intro.stadiumName.take(36), left + cardW / 2f, stadiumY, textRegular)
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

            fillPaint.color = colDeepNavy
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
        val h = 54f * s
        val starW = 54f * s
        val clockW = 114f * s
        val gap = 15f * s
        val stripeW = 10.5f * s
        val teamW = 120f * s
        val scoreW = 116f * s

        // 1. Cobalt Blue Starball Square
        fillPaint.shader = null
        fillPaint.color = colStarballBlue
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

        textRegular.textSize = 27f * s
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
            drawInBarGoal(activeGoal, barX, top, barW, h, stripeW, teamW, s)
        } else {
            drawTwoToneStripe(barX, top, stripeW, h, match.home.colorArgb.toInt(), match.home.secondaryColorArgb.toInt())

            val homePanelX = barX + stripeW
            drawChevronTeamPanel(homePanelX, top, teamW, h, match.home.abbreviation, isLeft = true, s = s)

            val scoreX = homePanelX + teamW
            val centerScoreX = scoreX + scoreW / 2f
            textRegular.textSize = 30f * s
            textRegular.color = Color.WHITE
            textRegular.textAlign = Paint.Align.CENTER
            val scoreBaseline = top + h / 2f - (textRegular.descent() + textRegular.ascent()) / 2f
            canvas.drawText(match.home.score.toString(), centerScoreX - 24f * s, scoreBaseline, textRegular)
            canvas.drawText(match.away.score.toString(), centerScoreX + 24f * s, scoreBaseline, textRegular)

            val divW = 2.4f * s
            val divH = 30f * s
            val divTop = top + (h - divH) / 2f
            fillPaint.shader = LinearGradient(
                centerScoreX, divTop, centerScoreX, divTop + divH,
                intArrayOf(Color.TRANSPARENT, colDividerGlow, colDividerGlow, Color.TRANSPARENT),
                floatArrayOf(0f, 0.25f, 0.75f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(centerScoreX - divW / 2f, divTop, centerScoreX + divW / 2f, divTop + divH, fillPaint)
            fillPaint.shader = null

            val awayPanelX = scoreX + scoreW
            drawChevronTeamPanel(awayPanelX, top, teamW, h, match.away.abbreviation, isLeft = false, s = s)

            drawTwoToneStripe(awayPanelX + teamW, top, stripeW, h, match.away.colorArgb.toInt(), match.away.secondaryColorArgb.toInt())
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
        s: Float,
    ) {
        drawTwoToneStripe(barX, top, stripeW, h, banner.accentColorArgb.toInt(), banner.secondaryColorArgb.toInt())
        drawChevronTeamPanel(barX + stripeW, top, teamW, h, banner.teamAbbr, isLeft = true, s = s)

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

        val emblemSize = 42f * s
        val emblemLeft = rightX + 10f * s
        val emblemTop = top + (h - emblemSize) / 2f
        val emblemBitmap = loadCachedLocalBitmap(banner.teamLogoUri)
        if (emblemBitmap != null) {
            drawBitmapFit(emblemBitmap, RectF(emblemLeft, emblemTop, emblemLeft + emblemSize, emblemTop + emblemSize))
        } else {
            fillPaint.color = banner.accentColorArgb.toInt()
            canvas.drawRoundRect(
                RectF(emblemLeft + 2f * s, emblemTop + 2f * s, emblemLeft + emblemSize - 2f * s, emblemTop + emblemSize - 2f * s),
                8f * s,
                8f * s,
                fillPaint,
            )
            textBold.textSize = 14f * s
            textBold.color = Color.WHITE
            textBold.textAlign = Paint.Align.CENTER
            val sb = emblemTop + emblemSize / 2f - (textBold.descent() + textBold.ascent()) / 2f
            canvas.drawText(banner.teamAbbr.take(3).uppercase(), emblemLeft + emblemSize / 2f, sb, textBold)
        }

        textBold.textSize = 28f * s
        textBold.color = Color.WHITE
        textBold.textAlign = Paint.Align.CENTER
        val textCenterX = emblemLeft + emblemSize + (rightX + rightW - (emblemLeft + emblemSize)) / 2f
        val goalBaseline = top + h / 2f - (textBold.descent() + textBold.ascent()) / 2f
        canvas.drawText("¡GOOOL!", textCenterX, goalBaseline, textBold)

        val glowH = 3.2f * s
        fillPaint.shader = LinearGradient(
            barX, top + h - glowH, barX + barW, top + h - glowH,
            intArrayOf(colWipeMagenta, colWipeViolet, colWipeBlue, colWipeCyan),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(barX, top + h - glowH, barX + barW, top + h, fillPaint)
        fillPaint.shader = null
    }

    private fun drawTwoToneStripe(x: Float, y: Float, w: Float, h: Float, topColor: Int, bottomColor: Int) {
        fillPaint.shader = null
        fillPaint.color = topColor
        canvas.drawRect(x, y, x + w, y + h / 2f, fillPaint)
        fillPaint.color = bottomColor
        canvas.drawRect(x, y + h / 2f, x + w, y + h, fillPaint)
    }

    private fun drawChevronTeamPanel(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        abbr: String,
        isLeft: Boolean,
        s: Float,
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
        strokePaint.strokeWidth = 4.5f * s
        canvas.drawPath(chevronPath, strokePaint)

        strokePaint.color = colChevronGlow
        strokePaint.strokeWidth = 2.0f * s
        canvas.drawPath(chevronPath, strokePaint)

        textRegular.textSize = 25f * s
        textRegular.color = Color.WHITE
        textRegular.textAlign = Paint.Align.CENTER
        val textCenterX = if (isLeft) x + (w - tipDepth * 0.55f) / 2f else x + tipDepth * 0.55f + (w - tipDepth * 0.55f) / 2f
        val baseline = y + h / 2f - (textRegular.descent() + textRegular.ascent()) / 2f
        canvas.drawText(abbr.take(3).uppercase(), textCenterX, baseline, textRegular)
    }

    private fun drawTransparentWatermarkIcon(
        logoUri: String,
        margin: Float,
        watermarkSizeDp: Float,
        offsetX: Float,
        offsetY: Float,
    ) {
        val logoBitmap = loadCachedLocalBitmap(logoUri) ?: return
        val maxSize = (watermarkSizeDp.coerceIn(24f, 96f) / 46f) * 68f * baseScale
        val horizMargin = 14f * baseScale
        val vertMargin = 6f * baseScale
        val availW = (width - horizMargin * 2f - maxSize).coerceAtLeast(0f)
        val availH = (height - vertMargin * 2f - maxSize).coerceAtLeast(0f)
        val left = horizMargin + availW * offsetX.coerceIn(0f, 1f)
        val top = vertMargin + availH * offsetY.coerceIn(0f, 1f)
        drawBitmapFit(logoBitmap, RectF(left, top, left + maxSize, top + maxSize))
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
        introBgBitmap?.takeIf { !it.isRecycled }?.recycle()
        uclFullLogoBitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmapCache.values.forEach { bmp ->
            bmp?.takeIf { !it.isRecycled }?.recycle()
        }
        bitmapCache.clear()
    }
}
