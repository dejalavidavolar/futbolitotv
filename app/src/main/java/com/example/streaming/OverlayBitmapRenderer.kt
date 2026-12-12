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
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.LocalMediaStorage
import com.example.model.GoalBanner
import com.example.model.GraphicsPack
import com.example.model.MatchIntroBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ReplayTransitionEvent
import com.example.model.TeamInfo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full-HD, animation-accurate broadcast overlay renderer burned directly into the live YouTube
 * RTMP stream and local MP4 backup at native encoder resolution (720p / 1080p):
 * - Crisp pixel-aligned 2024-26 UEFA Champions League scoreboard with exact 5-phase broadcast
 *   goal animation (2-color kit wipe -> royal-blue GOOOL reveal -> kinetic zoom -> restore wipe -> score digit roll)
 * - Pure crisp white supersampled ESPN broadcast wordmark (Top-Right, ~90% opacity)
 * - Animated 5-second UEFA Champions League Match Intro Card (fade/zoom + crest slide + light sheen)
 * - Exact 3D spherical UEFA Starball Replay Transition Wipe (cobalt glass + neon-lime/cyan rims)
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

    private val studioTypeface: Typeface = runCatching {
        ResourcesCompat.getFont(context, R.font.plus_jakarta_sans)
    }.getOrNull() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private val starballBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_starball)
    }.getOrNull()

    // High-resolution 3x supersampled pure-white ESPN wordmark for razor-sharp HD rendering
    private val espnLogoBitmap: Bitmap? = runCatching {
        val drawable = ContextCompat.getDrawable(context, R.drawable.ic_espn_logo) ?: return@runCatching null
        val targetW = 224 * 3
        val targetH = 56 * 3
        Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { bmp ->
            val c = Canvas(bmp)
            drawable.setBounds(0, 0, targetW, targetH)
            drawable.draw(c)
        }
    }.getOrNull()

    private val introCardH = height * 0.78f
    private val introCardW = minOf(width * 0.68f, introCardH * 1.48f)

    // Pre-decoded & pre-scaled at pipeline init so the Match Intro starts at locked 60fps with zero first-frame decode hitch
    private val introBgBitmap: Bitmap? = runCatching {
        val raw = BitmapFactory.decodeResource(context.resources, R.drawable.img_ucl_match_intro_bg) ?: return@runCatching null
        val targetW = (introCardW * 1.06f).roundToInt().coerceAtLeast(64)
        val targetH = (introCardH * 1.06f).roundToInt().coerceAtLeast(64)
        if (raw.width > targetW || raw.height > targetH) {
            Bitmap.createScaledBitmap(raw, targetW, targetH, true).also { scaled ->
                if (scaled !== raw) raw.recycle()
            }
        } else {
            raw
        }
    }.getOrNull()

    private val uclFullLogoBitmap: Bitmap? = runCatching {
        val raw = BitmapFactory.decodeResource(context.resources, R.drawable.ic_ucl_full_logo) ?: return@runCatching null
        val targetH = (introCardH * 0.30f).roundToInt().coerceAtLeast(32)
        val targetW = (targetH * (raw.width.toFloat() / raw.height.toFloat().coerceAtLeast(1f))).roundToInt().coerceAtLeast(32)
        if (raw.width > targetW * 2 || raw.height > targetH * 2) {
            Bitmap.createScaledBitmap(raw, targetW, targetH, true).also { scaled ->
                if (scaled !== raw) raw.recycle()
            }
        } else {
            raw
        }
    }.getOrNull()

    private val bitmapCache = mutableMapOf<String, Bitmap?>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    // Pure crisp white ESPN logo (~90% opacity) paired with premultiplied-alpha GLSL compositing
    private val espnWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        alpha = 230
    }
    private val espnShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 56
        colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textMedium = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(studioTypeface, Typeface.BOLD)
    }
    private val textBold = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(studioTypeface, Typeface.BOLD)
    }
    private val textGooolItalic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSkewX = -0.26f
        textScaleX = 0.80f
    }

    // Reusable paths & scratch rects to avoid per-frame allocations at 60fps
    private val scratchPath = Path()
    private val scratchRect = Rect()
    private val scratchRectF = RectF()
    private val scratchDstRectF = RectF()
    private val scratchFitRectF = RectF()
    private val scratchClipPath = Path()
    private val starballPaths = Array(12) { Path() }
    private val starballDrawOrder = IntArray(12)
    private val starballDepths = FloatArray(12)

    // Exact 2024-26 UEFA Champions League reference palette
    private val colStarballRoyal = Color.parseColor("#FF0A24EE")
    private val colClockText = Color.parseColor("#FF141928")
    private val colScoreCenterNavy = Color.parseColor("#FF030564")
    private val colTeamOuterRoyal = Color.parseColor("#FF0815CF")
    private val colTeamMidRoyal = Color.parseColor("#FF060FB5")
    private val colTeamInnerNavy = Color.parseColor("#FF040885")
    private val colGoalBarOuterBlue = Color.parseColor("#FF0610BD")
    private val colGoalBarCenterBlue = Color.parseColor("#FF0B22E8")

    private val starballStars: Array<FlatStar3D> = buildStarballGeometry()

    /**
     * Returns true whenever a real-time broadcast animation is active and needs per-frame rendering
     * on the GL thread (0% extra overhead during resting gameplay).
     */
    fun hasActiveAnimation(
        match: MatchState,
        replayTransition: ReplayTransitionEvent?,
    ): Boolean {
        return match.activeGoalBanner != null ||
            match.activeMatchIntro != null ||
            replayTransition != null
    }

    @Synchronized
    fun render(
        match: MatchState,
        overlay: OverlayConfig,
        replayTransition: ReplayTransitionEvent? = null,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val margin = (30f * baseScale).roundToInt().toFloat()

        when (overlay.graphicsPack) {
            GraphicsPack.CHAMPIONS -> {
                if (overlay.showScoreboard) {
                    // Sharp HD broadcast scoreboard scale proportional to 720p/1080p stream resolution
                    drawChampionsScoreboard(match, margin, baseScale * 0.78f, nowElapsedMs)
                }
                drawEspnBroadcastLogo(margin)
                match.activeMatchIntro?.let { intro ->
                    drawAnimatedChampionsMatchIntroCard(intro, match.home, match.away, nowElapsedMs)
                }
                if (match.isReplayActive) {
                    drawReplayCornerBadge(match, margin)
                }
                replayTransition?.let { event ->
                    drawChampionsStarballTransition(event, nowElapsedMs)
                }
            }
        }
    }

    private fun drawEspnBroadcastLogo(margin: Float) {
        val logo = espnLogoBitmap ?: return
        val logoH = (27.5f * baseScale).roundToInt().toFloat()
        val logoW = (logoH * 4.0f).roundToInt().toFloat()
        val left = (width - margin - logoW - 4f * baseScale).roundToInt().toFloat()
        val top = (margin + 4f * baseScale).roundToInt().toFloat()
        val shadowOffset = (1.5f * baseScale).coerceAtLeast(1f)
        scratchRect.set(0, 0, logo.width, logo.height)

        scratchDstRectF.set(
            left + shadowOffset,
            top + shadowOffset,
            left + logoW + shadowOffset,
            top + logoH + shadowOffset,
        )
        canvas.drawBitmap(logo, scratchRect, scratchDstRectF, espnShadowPaint)

        scratchDstRectF.set(left, top, left + logoW, top + logoH)
        canvas.drawBitmap(logo, scratchRect, scratchDstRectF, espnWhitePaint)
    }

    private fun drawReplayCornerBadge(match: MatchState, margin: Float) {
        val badgeH = (38f * baseScale).roundToInt().toFloat()
        val badgeW = (182f * baseScale).roundToInt().toFloat()
        val slant = 12f * baseScale
        val bottom = (height - margin).roundToInt().toFloat()
        val top = bottom - badgeH
        var ribbonLeft = margin

        // Show circular home club emblem smoothly beside the REPETICIÓN badge on home-team goal replays
        val homeEmblemBmp = if (match.lastReplayIsHomeGoal) {
            loadCachedLocalBitmap(match.home.logoUri)
        } else {
            null
        }
        if (homeEmblemBmp != null) {
            val circleDiameter = (50f * baseScale).roundToInt().toFloat()
            val radius = circleDiameter / 2f
            val cx = margin + radius
            val cy = top + badgeH / 2f

            fillPaint.shader = null
            fillPaint.color = Color.parseColor("#D6040A4E")
            canvas.drawCircle(cx, cy, radius, fillPaint)

            val innerR = radius * 0.78f
            scratchClipPath.reset()
            scratchClipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(scratchClipPath)
            scratchDstRectF.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
            drawBitmapFit(homeEmblemBmp, scratchDstRectF)
            canvas.restore()

            strokePaint.shader = null
            strokePaint.color = Color.parseColor("#E6FFFFFF")
            strokePaint.strokeWidth = 2.0f * baseScale
            canvas.drawCircle(cx, cy, radius - 1f * baseScale, strokePaint)

            ribbonLeft = margin + circleDiameter + 9f * baseScale
        }

        val ribbonRight = ribbonLeft + badgeW
        scratchPath.reset()
        scratchPath.moveTo(ribbonLeft, top)
        scratchPath.lineTo(ribbonRight, top)
        scratchPath.lineTo(ribbonRight - slant, bottom)
        scratchPath.lineTo(ribbonLeft, bottom)
        scratchPath.close()

        fillPaint.shader = LinearGradient(
            ribbonLeft, top, ribbonRight, bottom,
            intArrayOf(
                Color.parseColor("#88040C6B"),
                Color.parseColor("#920918A8"),
                Color.parseColor("#8606128A"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(scratchPath, fillPaint)
        fillPaint.shader = null

        val halfStroke = 0.8f * baseScale
        scratchClipPath.reset()
        scratchClipPath.moveTo(ribbonLeft + halfStroke, top + halfStroke)
        scratchClipPath.lineTo(ribbonRight - halfStroke, top + halfStroke)
        scratchClipPath.lineTo(ribbonRight - slant - halfStroke, bottom - halfStroke)
        scratchClipPath.lineTo(ribbonLeft + halfStroke, bottom - halfStroke)
        scratchClipPath.close()

        strokePaint.shader = LinearGradient(
            ribbonLeft, top, ribbonRight, top,
            intArrayOf(
                Color.parseColor("#A01A58FF"),
                Color.parseColor("#B42CC8FF"),
                Color.parseColor("#CC7AF53B"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        strokePaint.strokeWidth = 1.6f * baseScale
        canvas.drawPath(scratchClipPath, strokePaint)
        strokePaint.shader = null

        val starCx = ribbonLeft + 21f * baseScale
        val starCy = top + badgeH / 2f
        val rOuter = 7.6f * baseScale
        val rInner = rOuter * 0.45f
        scratchPath.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) rOuter else rInner
            val angle = Math.toRadians(-90.0 + i * 36.0)
            val px = starCx + (cos(angle) * r).toFloat()
            val py = starCy + (sin(angle) * r).toFloat()
            if (i == 0) scratchPath.moveTo(px, py) else scratchPath.lineTo(px, py)
        }
        scratchPath.close()
        fillPaint.color = Color.parseColor("#667AF53B")
        canvas.drawPath(scratchPath, fillPaint)
        strokePaint.color = Color.parseColor("#E8FFFFFF")
        strokePaint.strokeWidth = 1.3f * baseScale
        canvas.drawPath(scratchPath, strokePaint)

        textMedium.color = Color.parseColor("#F2FFFFFF")
        textMedium.textSize = 15.5f * baseScale
        textMedium.letterSpacing = 0.09f
        textMedium.textAlign = Paint.Align.LEFT
        val baseline = top + badgeH / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
        canvas.drawText("REPETICIÓN", starCx + rOuter + 9f * baseScale, baseline, textMedium)
        textMedium.letterSpacing = 0f
    }

    /**
     * Exact animated UEFA Champions League Match Intro Card synchronized to elapsedMs:
     * smooth fade+scale in, subtle background drift, staggered UCL logo & crests slide,
     * diagonal broadcast light sheen sweep, and smooth fade-out.
     */
    private fun drawAnimatedChampionsMatchIntroCard(
        intro: MatchIntroBanner,
        home: TeamInfo,
        away: TeamInfo,
        nowElapsedMs: Long,
    ) {
        val elapsed = (nowElapsedMs - intro.startedAtElapsedMs).coerceAtLeast(0L)
        if (elapsed >= 5_000L) return

        val inAlpha = easeOutCubic((elapsed / 480f).coerceIn(0f, 1f))
        val outAlpha = if (elapsed > 4_420L) {
            1f - easeOutCubic(((elapsed - 4_420L) / 520f).coerceIn(0f, 1f))
        } else {
            1f
        }
        val cardAlpha = (inAlpha * outAlpha).coerceIn(0f, 1f)
        if (cardAlpha <= 0.01f) return

        val cardScale = when {
            elapsed < 540L -> 0.90f + 0.10f * easeOutCubic(elapsed / 540f)
            elapsed > 4_420L -> 1.0f + 0.045f * easeOutCubic(((elapsed - 4_420L) / 540f).coerceIn(0f, 1f))
            else -> 1.0f
        }
        val bgDriftScale = 1.00f + 0.045f * (elapsed / 4_900f).coerceIn(0f, 1f)
        val uclLogoP = easeOutCubic(((elapsed - 80L) / 420f).coerceIn(0f, 1f))
        val crestP = easeOutCubic(((elapsed - 150L) / 460f).coerceIn(0f, 1f))
        val textP = easeOutCubic(((elapsed - 250L) / 420f).coerceIn(0f, 1f))

        val sheenP = when {
            elapsed < 680L -> easeOutCubic((elapsed / 680f).coerceIn(0f, 1f))
            elapsed in 4_420L..4_940L -> easeOutCubic(((elapsed - 4_420L) / 520f).coerceIn(0f, 1f))
            else -> -1f
        }

        val cardH = introCardH
        val cardW = introCardW
        val left = (width - cardW) / 2f
        val top = (height - cardH) / 2f
        scratchRectF.set(left, top, left + cardW, top + cardH)

        // Zero-allocation direct alpha rendering (eliminates two ~6MB saveLayerAlpha offscreen copies per frame!)
        canvas.save()
        canvas.scale(cardScale, cardScale, width / 2f, height / 2f)
        canvas.clipRect(scratchRectF)

        val bgAlphaInt = (cardAlpha * 255f).roundToInt().coerceIn(0, 255)

        // Drifting pre-scaled background
        introBgBitmap?.let { bg ->
            canvas.save()
            canvas.scale(bgDriftScale, bgDriftScale, scratchRectF.centerX(), scratchRectF.centerY())
            bitmapPaint.alpha = bgAlphaInt
            scratchRect.set(0, 0, bg.width, bg.height)
            canvas.drawBitmap(bg, scratchRect, scratchRectF, bitmapPaint)
            bitmapPaint.alpha = 255
            canvas.restore()
        } ?: run {
            fillPaint.shader = null
            fillPaint.color = colStarballRoyal
            fillPaint.alpha = bgAlphaInt
            canvas.drawRect(scratchRectF, fillPaint)
            fillPaint.alpha = 255
        }

        // Staggered UCL full logo
        val logoAlpha = (uclLogoP * cardAlpha * 255f).roundToInt().coerceIn(0, 255)
        if (logoAlpha > 2) {
            uclFullLogoBitmap?.let { logo ->
                val logoH = cardH * 0.275f
                val logoW = logoH * (logo.width.toFloat() / logo.height.toFloat().coerceAtLeast(1f))
                val logoLeft = left + (cardW - logoW) / 2f
                val logoTop = top + cardH * 0.085f
                val logoScale = 0.88f + 0.12f * uclLogoP
                canvas.save()
                canvas.scale(logoScale, logoScale, logoLeft + logoW / 2f, logoTop + logoH / 2f)
                bitmapPaint.alpha = logoAlpha
                scratchRect.set(0, 0, logo.width, logo.height)
                scratchDstRectF.set(logoLeft, logoTop, logoLeft + logoW, logoTop + logoH)
                canvas.drawBitmap(logo, scratchRect, scratchDstRectF, bitmapPaint)
                bitmapPaint.alpha = 255
                canvas.restore()
            }
        }

        // Staggered sliding team crests (direct alpha, zero saveLayer)
        val crestSize = cardH * 0.365f
        val crestTop = top + cardH * 0.21f
        val slideOffset = 42f * baseScale * (1f - crestP)
        val homeCenterX = left + cardW * 0.285f - slideOffset
        val awayCenterX = left + cardW * 0.715f + slideOffset
        val crestAlpha = (crestP * cardAlpha * 255f).roundToInt().coerceIn(0, 255)

        if (crestAlpha > 2) {
            drawIntroTeamCrest(home, homeCenterX, crestTop + crestSize / 2f, crestSize, crestAlpha)
            drawIntroTeamCrest(away, awayCenterX, crestTop + crestSize / 2f, crestSize, crestAlpha)
        }

        // Team names & stadium name
        val textAlpha = (textP * cardAlpha * 255f).roundToInt().coerceIn(0, 255)
        if (textAlpha > 2) {
            val nameY = crestTop + crestSize + cardH * 0.095f
            textMedium.color = Color.argb(textAlpha, 255, 255, 255)
            textMedium.textSize = cardH * 0.056f
            textMedium.textAlign = Paint.Align.CENTER
            canvas.drawText(home.name.take(24), homeCenterX, nameY, textMedium)
            canvas.drawText(away.name.take(24), awayCenterX, nameY, textMedium)

            if (intro.stadiumName.isNotBlank()) {
                val stadiumY = top + cardH * 0.875f + (1f - textP) * 14f * baseScale
                textMedium.textSize = cardH * 0.050f
                canvas.drawText(intro.stadiumName.take(36), left + cardW / 2f, stadiumY, textMedium)
            }
            textMedium.color = Color.WHITE
        }

        // Broadcast light sheen sweep across intro card
        if (sheenP in 0.01f..0.99f) {
            val bandW = cardW * 0.55f
            val startX = left - bandW + (cardW + bandW * 1.4f) * sheenP
            fillPaint.shader = LinearGradient(
                startX, top, startX + bandW, top,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb((56 * cardAlpha).roundToInt(), 44, 229, 255),
                    Color.argb((72 * cardAlpha).roundToInt(), 255, 255, 255),
                    Color.argb((46 * cardAlpha).roundToInt(), 122, 247, 60),
                    Color.TRANSPARENT,
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(scratchRectF, fillPaint)
            fillPaint.shader = null
        }

        canvas.restore()
    }

    private fun drawIntroTeamCrest(
        team: TeamInfo,
        cx: Float,
        cy: Float,
        size: Float,
        alphaInt: Int,
    ) {
        val bmp = loadCachedLocalBitmap(team.logoUri)
        if (bmp != null) {
            bitmapPaint.alpha = alphaInt
            scratchDstRectF.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
            drawBitmapFit(bmp, scratchDstRectF)
            bitmapPaint.alpha = 255
        } else {
            val r = size * 0.46f
            fillPaint.shader = LinearGradient(
                cx, cy - r, cx, cy + r,
                intArrayOf(team.colorArgb.toInt(), team.secondaryColorArgb.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
            fillPaint.alpha = alphaInt
            canvas.drawCircle(cx, cy, r, fillPaint)
            fillPaint.shader = null

            strokePaint.color = Color.argb(alphaInt, 255, 255, 255)
            strokePaint.strokeWidth = size * 0.03f
            canvas.drawCircle(cx, cy, r, strokePaint)

            fillPaint.color = colScoreCenterNavy
            fillPaint.alpha = alphaInt
            canvas.drawCircle(cx, cy, r * 0.72f, fillPaint)
            fillPaint.alpha = 255

            textBold.color = Color.argb(alphaInt, 255, 255, 255)
            textBold.textSize = size * 0.24f
            textBold.textAlign = Paint.Align.CENTER
            val baseY = cy - (textBold.descent() + textBold.ascent()) / 2f
            canvas.drawText(team.abbreviation.take(3).uppercase(), cx, baseY, textBold)
            textBold.color = Color.WHITE
        }
    }

    /**
     * Pixel-aligned HD Champions League Scoreboard with exact 5-phase broadcast goal animation:
     * 1. 0..410ms: Scoring team's 2-color horizontal kit bar expands across the match bar
     * 2. 410..730ms: Electric royal-blue push-wipe unveils bold condensed italic "GOOOL"
     * 3. 730..1550ms: Brief crisp hold + dramatic kinetic zoom-in slant expansion of "GOOOL"
     * 4. 1550..1830ms: Resting scoreboard wipes back in holding previousScore
     * 5. 1830..2450ms: Vertical slot-machine digit roll from previousScore -> newScore
     */
    private fun drawChampionsScoreboard(
        match: MatchState,
        margin: Float,
        s: Float,
        nowElapsedMs: Long,
    ) {
        val left = margin.roundToInt().toFloat()
        val top = margin.roundToInt().toFloat()
        val h = (50f * s).roundToInt().toFloat()
        val starW = (50f * s).roundToInt().toFloat()
        val clockW = (108f * s).roundToInt().toFloat()
        val gap = (7.5f * s).roundToInt().toFloat()
        val stripeW = (7.8f * s).roundToInt().toFloat()
        val teamW = (106f * s).roundToInt().toFloat()
        val scoreW = (100f * s).roundToInt().toFloat()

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

        // 3. Main Match Bar (strictly clipped for crisp UEFA wipes & kinetic GOOOL zoom)
        val barX = clockX + clockW + gap
        val barW = stripeW + teamW + scoreW + teamW + stripeW

        canvas.save()
        canvas.clipRect(barX, top, barX + barW, top + h)

        val activeGoal = match.activeGoalBanner
        if (activeGoal == null) {
            drawRestingMatchBar(
                match = match,
                barX = barX,
                top = top,
                stripeW = stripeW,
                teamW = teamW,
                scoreW = scoreW,
                h = h,
                s = s,
                homeScore = match.home.score,
                awayScore = match.away.score,
                homeRollingFrom = null,
                awayRollingFrom = null,
                rollProgress = 0f,
            )
        } else {
            drawAnimatedGoalMatchBar(
                match = match,
                goal = activeGoal,
                barX = barX,
                top = top,
                barW = barW,
                stripeW = stripeW,
                teamW = teamW,
                scoreW = scoreW,
                h = h,
                s = s,
                nowElapsedMs = nowElapsedMs,
            )
        }

        canvas.restore()
    }

    private fun drawAnimatedGoalMatchBar(
        match: MatchState,
        goal: GoalBanner,
        barX: Float,
        top: Float,
        barW: Float,
        stripeW: Float,
        teamW: Float,
        scoreW: Float,
        h: Float,
        s: Float,
        nowElapsedMs: Long,
    ) {
        val elapsed = (nowElapsedMs - goal.startedAtElapsedMs).coerceAtLeast(0L)
        val fromLeft = goal.isHome
        val topKitColor = goal.accentColorArgb.toInt()
        val bottomKitColor = goal.secondaryColorArgb.toInt()
        val oldHome = if (goal.isHome) goal.previousScore else match.home.score
        val oldAway = if (!goal.isHome) goal.previousScore else match.away.score

        when {
            // Phase 1: Scoring team's 2-color horizontal kit bar expands across the resting match bar (0..410ms)
            elapsed < 410L -> {
                drawRestingMatchBar(match, barX, top, stripeW, teamW, scoreW, h, s, oldHome, oldAway, null, null, 0f)
                val wipeP = easeBroadcastWipe((elapsed / 280f).coerceIn(0f, 1f))
                val drawW = barW * wipeP
                val startX = if (fromLeft) barX else barX + barW - drawW
                fillPaint.shader = null
                fillPaint.color = topKitColor
                canvas.drawRect(startX, top, startX + drawW, top + h / 2f, fillPaint)
                fillPaint.color = bottomKitColor
                canvas.drawRect(startX, top + h / 2f, startX + drawW, top + h, fillPaint)
            }

            // Phase 2: Royal-blue push-wipe sweeps over 2-color kit bar unveiling "GOOOL" (410..730ms)
            elapsed < 730L -> {
                fillPaint.shader = null
                fillPaint.color = topKitColor
                canvas.drawRect(barX, top, barX + barW, top + h / 2f, fillPaint)
                fillPaint.color = bottomKitColor
                canvas.drawRect(barX, top + h / 2f, barX + barW, top + h, fillPaint)

                val revealP = easeBroadcastWipe(((elapsed - 410L) / 320f).coerceIn(0f, 1f))
                drawKineticGooolBar(barX, top, barW, h, s, revealP, fromLeft, zoomProgress = 0f)
            }

            // Phase 3: Brief crisp hold (730..1030ms) + dramatic kinetic zoom-in slant expansion (1030..1550ms)
            elapsed < 1_550L -> {
                val zoomP = if (elapsed < 1_030L) {
                    0.14f * ((elapsed - 730L) / 300f).coerceIn(0f, 1f)
                } else {
                    val t = ((elapsed - 1_030L) / 520f).coerceIn(0f, 1f)
                    0.14f + 0.86f * easeKineticZoomIn(t)
                }
                drawKineticGooolBar(barX, top, barW, h, s, revealFraction = 1f, fromLeft = fromLeft, zoomProgress = zoomP)
            }

            // Phase 4: Resting match bar wipes back cleanly holding previousScore (1550..1830ms)
            elapsed < 1_830L -> {
                drawKineticGooolBar(barX, top, barW, h, s, revealFraction = 1f, fromLeft = fromLeft, zoomProgress = 1f)
                val restoreP = easeBroadcastWipe(((elapsed - 1_550L) / 280f).coerceIn(0f, 1f))
                val revealW = barW * restoreP
                val clipL = if (fromLeft) barX else barX + barW - revealW
                canvas.save()
                canvas.clipRect(clipL, top, clipL + revealW, top + h)
                drawRestingMatchBar(match, barX, top, stripeW, teamW, scoreW, h, s, oldHome, oldAway, null, null, 0f)
                canvas.restore()
            }

            // Phase 5: Beat on old score (1830..1940ms), then vertical slot-machine score roll (1940..2230ms)
            else -> {
                val rollP = if (elapsed < 1_940L) {
                    0f
                } else {
                    easeOutCubic(((elapsed - 1_940L) / 290f).coerceIn(0f, 1f))
                }
                drawRestingMatchBar(
                    match = match,
                    barX = barX,
                    top = top,
                    stripeW = stripeW,
                    teamW = teamW,
                    scoreW = scoreW,
                    h = h,
                    s = s,
                    homeScore = match.home.score,
                    awayScore = match.away.score,
                    homeRollingFrom = if (goal.isHome && rollP < 0.999f) goal.previousScore else null,
                    awayRollingFrom = if (!goal.isHome && rollP < 0.999f) goal.previousScore else null,
                    rollProgress = rollP,
                )
            }
        }
    }

    private fun drawRestingMatchBar(
        match: MatchState,
        barX: Float,
        top: Float,
        stripeW: Float,
        teamW: Float,
        scoreW: Float,
        h: Float,
        s: Float,
        homeScore: Int,
        awayScore: Int,
        homeRollingFrom: Int?,
        awayRollingFrom: Int?,
        rollProgress: Float,
    ) {
        val barW = stripeW + teamW + scoreW + teamW + stripeW
        fillPaint.shader = null
        fillPaint.color = colScoreCenterNavy
        canvas.drawRect(barX, top, barX + barW, top + h, fillPaint)

        drawTwoToneStripe(barX, top, stripeW, h, match.home.colorArgb.toInt(), match.home.secondaryColorArgb.toInt())

        val homePanelX = barX + stripeW
        drawTeamPanel(homePanelX, top, teamW, h, match.home.abbreviation, isLeft = true, s = s)

        val scoreX = homePanelX + teamW
        val centerScoreX = scoreX + scoreW / 2f
        textMedium.textSize = 28f * s
        textMedium.textAlign = Paint.Align.CENTER
        val baseBaseline = top + h / 2f - (textMedium.descent() + textMedium.ascent()) / 2f
        val travel = h * 0.88f

        drawSlotRollDigit(
            cx = centerScoreX - 24f * s,
            top = top,
            h = h,
            baseBaseline = baseBaseline,
            currentScore = homeScore,
            rollingFrom = homeRollingFrom,
            rollProgress = rollProgress,
            travel = travel,
        )
        drawSlotRollDigit(
            cx = centerScoreX + 24f * s,
            top = top,
            h = h,
            baseBaseline = baseBaseline,
            currentScore = awayScore,
            rollingFrom = awayRollingFrom,
            rollProgress = rollProgress,
            travel = travel,
        )

        val awayPanelX = scoreX + scoreW
        drawTeamPanel(awayPanelX, top, teamW, h, match.away.abbreviation, isLeft = false, s = s)

        drawTwoToneStripe(awayPanelX + teamW, top, stripeW, h, match.away.colorArgb.toInt(), match.away.secondaryColorArgb.toInt())
    }

    private fun drawSlotRollDigit(
        cx: Float,
        top: Float,
        h: Float,
        baseBaseline: Float,
        currentScore: Int,
        rollingFrom: Int?,
        rollProgress: Float,
        travel: Float,
    ) {
        if (rollingFrom == null) {
            textMedium.color = Color.WHITE
            canvas.drawText(currentScore.toString(), cx, baseBaseline, textMedium)
            return
        }
        val p = rollProgress.coerceIn(0f, 1f)
        canvas.save()
        canvas.clipRect(cx - h, top, cx + h, top + h)

        val oldAlpha = ((1f - p * 1.25f).coerceIn(0f, 1f) * 255f).roundToInt()
        if (oldAlpha > 2) {
            textMedium.color = Color.argb(oldAlpha, 255, 255, 255)
            canvas.drawText(rollingFrom.toString(), cx, baseBaseline + p * travel, textMedium)
        }
        val newAlpha = ((p * 1.35f).coerceIn(0f, 1f) * 255f).roundToInt()
        if (newAlpha > 2) {
            textMedium.color = Color.argb(newAlpha, 255, 255, 255)
            canvas.drawText(currentScore.toString(), cx, baseBaseline - (1f - p) * travel, textMedium)
        }
        textMedium.color = Color.WHITE
        canvas.restore()
    }

    private fun drawKineticGooolBar(
        barX: Float,
        top: Float,
        barW: Float,
        h: Float,
        s: Float,
        revealFraction: Float,
        fromLeft: Boolean,
        zoomProgress: Float,
    ) {
        val clipW = barW * revealFraction.coerceIn(0f, 1f)
        if (clipW <= 0.5f) return
        val clipLeft = if (fromLeft) barX else barX + barW - clipW
        val clipRight = clipLeft + clipW

        canvas.save()
        canvas.clipRect(clipLeft, top, clipRight, top + h)

        fillPaint.shader = LinearGradient(
            barX, top, barX + barW, top,
            intArrayOf(colGoalBarOuterBlue, colGoalBarCenterBlue, colGoalBarOuterBlue),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(barX, top, barX + barW, top + h, fillPaint)
        fillPaint.shader = null

        val zoomScaleX = 0.96f + zoomProgress * 2.25f
        val zoomScaleY = 1.00f + zoomProgress * 1.95f
        textGooolItalic.textSize = 34f * s
        textGooolItalic.textScaleX = 0.78f + zoomProgress * 0.14f
        textGooolItalic.letterSpacing = 0.04f + zoomProgress * 0.03f

        canvas.save()
        canvas.translate(barX + barW / 2f, top + h / 2f)
        canvas.scale(zoomScaleX, zoomScaleY)
        val baseline = -(textGooolItalic.descent() + textGooolItalic.ascent()) / 2f
        canvas.drawText("GOOOL", 0f, baseline, textGooolItalic)
        canvas.restore()

        canvas.restore()
    }

    /**
     * Exact 3D spherical UEFA Champions League Starball Replay Transition Wipe burned directly
     * into the live stream across Live <-> Replay cuts.
     */
    private fun drawChampionsStarballTransition(
        event: ReplayTransitionEvent,
        nowElapsedMs: Long,
    ) {
        val duration = event.durationMs.coerceAtLeast(620L).toFloat()
        val rawP = ((nowElapsedMs - event.startedAtElapsedMs).coerceAtLeast(0L) / duration).coerceIn(0f, 1f)
        val p = easeStarballSweep(rawP)
        if (p <= 0.005f || p >= 0.995f) return

        val scale = if (p < 0.42f) {
            val t = (p / 0.42f).coerceIn(0f, 1f)
            0.46f + 0.72f * (1f - (1f - t) * (1f - t))
        } else {
            val t = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
            1.18f + 3.40f * (t * t)
        }

        val centerXFrac = if (p < 0.35f) {
            0.66f - 0.16f * (p / 0.35f).coerceIn(0f, 1f)
        } else {
            val t = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            0.50f + 0.24f * (t * t)
        }
        val centerYFrac = if (p < 0.35f) {
            0.46f + 0.04f * (p / 0.35f).coerceIn(0f, 1f)
        } else {
            val t = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            0.50f + 0.28f * (t * t)
        }

        val starballAlpha = when {
            p < 0.12f -> (p / 0.12f).coerceIn(0f, 1f)
            p <= 0.78f -> 1f
            else -> ((1f - p) / 0.22f).coerceIn(0f, 1f)
        }

        val yawRad = ((-16f + 44f * p) * PI / 180.0).toFloat()
        val pitchRad = ((12f - 24f * p) * PI / 180.0).toFloat()
        val rollRad = ((-10f + 32f * p) * PI / 180.0).toFloat()

        val cx = width * centerXFrac
        val cy = height * centerYFrac
        val baseRadius = height * 0.56f * scale
        val camDist = 3.10f
        val zHorizon = 1f / camDist
        val apparentRadius = camDist / sqrt(camDist * camDist - 1f)
        val clipRadius = baseRadius * apparentRadius

        val gradStartX = cx - clipRadius * 0.85f
        val gradStartY = cy - clipRadius * 0.55f
        val gradEndX = cx + clipRadius * 0.85f
        val gradEndY = cy + clipRadius * 0.65f

        val blueShader = LinearGradient(
            gradStartX, gradStartY, gradEndX, gradEndY,
            intArrayOf(
                Color.argb((192 * starballAlpha).roundToInt(), 0x1A, 0x58, 0xFF),
                Color.argb((208 * starballAlpha).roundToInt(), 0x0E, 0x2C, 0xF8),
                Color.argb((214 * starballAlpha).roundToInt(), 0x06, 0x16, 0xC9),
                Color.argb((196 * starballAlpha).roundToInt(), 0x0E, 0x2C, 0xF8),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )

        val rimShader = LinearGradient(
            gradStartX, gradStartY, gradEndX, gradEndY,
            intArrayOf(
                Color.argb((232 * starballAlpha).roundToInt(), 0x2C, 0xC8, 0xFF),
                Color.argb((246 * starballAlpha).roundToInt(), 0x7A, 0xF5, 0x3B),
                Color.argb((240 * starballAlpha).roundToInt(), 0x39, 0xE2, 0x5B),
                Color.argb((226 * starballAlpha).roundToInt(), 0x7A, 0xF5, 0x3B),
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )

        val glowShader = LinearGradient(
            gradStartX, gradStartY, gradEndX, gradEndY,
            intArrayOf(
                Color.argb((98 * starballAlpha).roundToInt(), 0x2C, 0xC8, 0xFF),
                Color.argb((114 * starballAlpha).roundToInt(), 0x7A, 0xF5, 0x3B),
                Color.argb((98 * starballAlpha).roundToInt(), 0x39, 0xE2, 0x5B),
            ),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP,
        )

        // Precompute combined 3x3 rotation matrix R = Rz(roll) * Rx(pitch) * Ry(yaw) once per frame
        val cyA = cos(yawRad)
        val syA = sin(yawRad)
        val cxA = cos(pitchRad)
        val sxA = sin(pitchRad)
        val czA = cos(rollRad)
        val szA = sin(rollRad)
        val m00 = czA * cyA + szA * sxA * syA
        val m01 = -szA * cxA
        val m02 = czA * syA - szA * sxA * cyA
        val m10 = szA * cyA - czA * sxA * syA
        val m11 = czA * cxA
        val m12 = szA * syA + czA * sxA * cyA
        val m20 = -cxA * syA
        val m21 = sxA
        val m22 = cxA * cyA

        // Zero-allocation matrix projection & painter's-algorithm depth sort for locked 60fps Starball wipe
        var visibleCount = 0
        for (i in starballStars.indices) {
            val star = starballStars[i]
            val rcz = m20 * star.cx + m21 * star.cy + m22 * star.cz
            if (rcz < -0.18f) continue
            val path = starballPaths[i]
            path.reset()
            val xs = star.contourX
            val ys = star.contourY
            val zs = star.contourZ
            for (idx in xs.indices) {
                val vx = xs[idx]
                val vy = ys[idx]
                val vz = zs[idx]
                val rx = m00 * vx + m01 * vy + m02 * vz
                val ry = m10 * vx + m11 * vy + m12 * vz
                val rz = m20 * vx + m21 * vy + m22 * vz
                val sx: Float
                val sy: Float
                if (rz >= zHorizon) {
                    val factor = (camDist / (camDist - rz)) * baseRadius
                    sx = cx + rx * factor
                    sy = cy + ry * factor
                } else {
                    val xyLen = hypot(rx, ry).coerceAtLeast(1e-5f)
                    val overR = clipRadius * (1.03f + (zHorizon - rz) * 0.42f)
                    sx = cx + (rx / xyLen) * overR
                    sy = cy + (ry / xyLen) * overR
                }
                if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            path.close()
            starballDrawOrder[visibleCount] = i
            starballDepths[visibleCount] = rcz
            visibleCount++
        }
        // Insertion sort (<= 12 elements, zero allocations)
        for (i in 1 until visibleCount) {
            val keyIdx = starballDrawOrder[i]
            val keyZ = starballDepths[i]
            var j = i - 1
            while (j >= 0 && starballDepths[j] > keyZ) {
                starballDrawOrder[j + 1] = starballDrawOrder[j]
                starballDepths[j + 1] = starballDepths[j]
                j--
            }
            starballDrawOrder[j + 1] = keyIdx
            starballDepths[j + 1] = keyZ
        }

        scratchClipPath.reset()
        scratchRectF.set(cx - clipRadius, cy - clipRadius, cx + clipRadius, cy + clipRadius)
        scratchClipPath.addOval(scratchRectF, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(scratchClipPath)

        val thinStroke = 3.2f * baseScale * (0.85f + 0.32f * scale.coerceAtMost(2.4f))
        val auraStroke = thinStroke * 2.8f
        val specularShader = RadialGradient(
            cx - clipRadius * 0.18f,
            cy - clipRadius * 0.24f,
            (clipRadius * 0.78f).coerceAtLeast(1f),
            Color.argb((48 * starballAlpha).roundToInt().coerceIn(0, 255), 0x2C, 0xC8, 0xFF),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )

        for (k in 0 until visibleCount) {
            val starIdx = starballDrawOrder[k]
            val centerZ = starballDepths[k]
            val starPath = starballPaths[starIdx]

            fillPaint.shader = blueShader
            canvas.drawPath(starPath, fillPaint)

            if (centerZ > 0.22f) {
                fillPaint.shader = specularShader
                canvas.drawPath(starPath, fillPaint)
            }
            fillPaint.shader = null

            strokePaint.shader = glowShader
            strokePaint.strokeWidth = auraStroke
            canvas.drawPath(starPath, strokePaint)

            strokePaint.shader = rimShader
            strokePaint.strokeWidth = thinStroke
            canvas.drawPath(starPath, strokePaint)
        }
        strokePaint.shader = null
        canvas.restore()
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
        scratchPath.reset()
        if (isLeft) {
            scratchPath.moveTo(x, y)
            scratchPath.lineTo(x + w - curveDepth, y)
            scratchPath.quadTo(x + w + curveDepth * 0.35f, y + h / 2f, x + w - curveDepth, y + h)
            scratchPath.lineTo(x, y + h)
            scratchPath.close()
        } else {
            scratchPath.moveTo(x + w, y)
            scratchPath.lineTo(x + curveDepth, y)
            scratchPath.quadTo(x - curveDepth * 0.35f, y + h / 2f, x + curveDepth, y + h)
            scratchPath.lineTo(x + w, y + h)
            scratchPath.close()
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
        canvas.drawPath(scratchPath, fillPaint)
        fillPaint.shader = null

        textMedium.textSize = 24.5f * s
        textMedium.color = Color.WHITE
        textMedium.textAlign = Paint.Align.CENTER
        val textCenterX = if (isLeft) {
            x + (w - curveDepth * 0.45f) / 2f
        } else {
            x + curveDepth * 0.45f + (w - curveDepth * 0.45f) / 2f
        }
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
        scratchRect.set(0, 0, bmp.width, bmp.height)
        scratchFitRectF.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, scratchRect, scratchFitRectF, bitmapPaint)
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
        introBgBitmap?.takeIf { !it.isRecycled }?.recycle()
        uclFullLogoBitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmapCache.values.forEach { bmp ->
            bmp?.takeIf { !it.isRecycled }?.recycle()
        }
        bitmapCache.clear()
    }

    // --- Smooth easing helpers matching Compose animations ---
    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeBroadcastWipe(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return 1f - (1f - x).pow(2.4f)
    }

    private fun easeKineticZoomIn(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (1.25f - 0.25f * x)
    }

    private fun easeStarballSweep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    // --- 3D Icosahedral Starball Geometry for Replay Transition ---
    private data class Vec3D(val x: Float, val y: Float, val z: Float) {
        fun dot(o: Vec3D): Float = x * o.x + y * o.y + z * o.z
        fun cross(o: Vec3D): Vec3D = Vec3D(
            y * o.z - z * o.y,
            z * o.x - x * o.z,
            x * o.y - y * o.x,
        )
        operator fun plus(o: Vec3D): Vec3D = Vec3D(x + o.x, y + o.y, z + o.z)
        operator fun times(s: Float): Vec3D = Vec3D(x * s, y * s, z * s)
        fun normalize(): Vec3D {
            val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
            return Vec3D(x / len, y / len, z / len)
        }
        fun rotateX(rad: Float): Vec3D {
            val c = cos(rad)
            val s = sin(rad)
            return Vec3D(x, y * c - z * s, y * s + z * c)
        }
        fun rotateY(rad: Float): Vec3D {
            val c = cos(rad)
            val s = sin(rad)
            return Vec3D(x * c + z * s, y, -x * s + z * c)
        }
        fun rotateZ(rad: Float): Vec3D {
            val c = cos(rad)
            val s = sin(rad)
            return Vec3D(x * c - y * s, x * s + y * c, z)
        }
    }

    private class FlatStar3D(
        val cx: Float,
        val cy: Float,
        val cz: Float,
        val contourX: FloatArray,
        val contourY: FloatArray,
        val contourZ: FloatArray,
    )

    private fun buildStarballGeometry(): Array<FlatStar3D> {
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val rawVerts = listOf(
            Vec3D(0f, 1f, phi),
            Vec3D(0f, -1f, phi),
            Vec3D(0f, 1f, -phi),
            Vec3D(0f, -1f, -phi),
            Vec3D(1f, phi, 0f),
            Vec3D(-1f, phi, 0f),
            Vec3D(1f, -phi, 0f),
            Vec3D(-1f, -phi, 0f),
            Vec3D(phi, 0f, 1f),
            Vec3D(-phi, 0f, 1f),
            Vec3D(phi, 0f, -1f),
            Vec3D(-phi, 0f, -1f),
        ).map { it.normalize() }

        val alignX = atan2(1f, phi)
        val verts = rawVerts.map { it.rotateX(alignX) }

        return Array(verts.size) { idx ->
            val center = verts[idx]
            val neighbors = verts.filterIndexed { j, v -> j != idx && v.dot(center) > 0.40f }
            val ref = if (abs(center.x) < 0.8f) Vec3D(1f, 0f, 0f) else Vec3D(0f, 1f, 0f)
            val u = center.cross(ref).normalize()
            val v = center.cross(u).normalize()
            val ordered = neighbors.sortedBy { n -> atan2(n.dot(v), n.dot(u)) }

            val keyPoints = ArrayList<Vec3D>(10)
            for (k in 0 until 5) {
                val nCurr = ordered[k]
                val nNext = ordered[(k + 1) % 5]
                val tip = (center + nCurr).normalize()
                val faceCenter = (center + nCurr + nNext).normalize()
                val valley = (center * 0.62f + faceCenter * 0.38f).normalize()
                keyPoints.add(tip)
                keyPoints.add(valley)
            }

            val subdivPerEdge = 2
            val totalPts = 10 * subdivPerEdge
            val xs = FloatArray(totalPts)
            val ys = FloatArray(totalPts)
            val zs = FloatArray(totalPts)
            var out = 0
            for (k in 0 until 10) {
                val a = keyPoints[k]
                val b = keyPoints[(k + 1) % 10]
                for (step in 0 until subdivPerEdge) {
                    val t = step.toFloat() / subdivPerEdge.toFloat()
                    val pt = (a * (1f - t) + b * t).normalize()
                    xs[out] = pt.x
                    ys[out] = pt.y
                    zs[out] = pt.z
                    out++
                }
            }
            FlatStar3D(
                cx = center.x,
                cy = center.y,
                cz = center.z,
                contourX = xs,
                contourY = ys,
                contourZ = zs,
            )
        }
    }
}
