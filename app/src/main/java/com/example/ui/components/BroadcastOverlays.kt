package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GoalBanner
import com.example.model.MatchIntroBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.StreamConnectionState
import com.example.model.TeamInfo
import com.example.ui.theme.StudioSansFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Exact Champions League broadcast palette sampled from reference graphics
private val UclStarballBlue = Color(0xFF0011BB)
private val UclDeepNavy = Color(0xFF020056)
private val UclRoyalEdge = Color(0xFF1124F0)
private val UclRoyalMid = Color(0xFF0B1CCB)
private val UclNavyFade = Color(0xFF060E78)
private val UclChevronGlow = Color(0xFF1E5EFF)
private val UclDividerGlow = Color(0xFF1868FF)
private val UclWipeMagenta = Color(0xFFCA32FA)
private val UclWipeViolet = Color(0xFF772FF8)
private val UclWipeBlue = Color(0xFF1144F0)
private val UclWipeCyan = Color(0xFF338EF7)

private const val PHASE_RESTING = 0
private const val PHASE_STRIKER_SHOT = 1
private const val PHASE_CHUPETE_CELEBRATION = 2
private const val PHASE_GOAL_TEXT = 3

/**
 * Broadcast overlay layer:
 * - Configurable-size Champions League scoreboard pinned Top-Left with modern pro broadcast goal animations
 *   (Home: athletic striker volley + authentic Chupete Suazo celebration + ¡GOOOL!; Away: striker volley + ¡GOOOL!)
 * - Configurable-size transparent icon-only channel watermark pinned Top-Right (zero background, zero text)
 * - Authentic 5-second Champions League Match Intro Card centered over the feed when starting the match clock
 */
@Composable
fun BroadcastOverlayLayer(
    match: MatchState,
    overlay: OverlayConfig,
    connectionState: StreamConnectionState,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // 1. Exact Champions League Scoreboard (always Top-Left, user-configurable size)
        if (overlay.showScoreboard) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .testTag("live_scoreboard_overlay"),
            ) {
                ChampionsScoreboardGraphic(
                    match = match,
                    scale = overlay.scoreboardScale,
                )
            }
        }

        // 2. Transparent Icon-Only Channel Watermark (Top-Right, user-configurable size, no background, no text)
        if (overlay.showWatermark && !overlay.watermarkLogoUri.isNullOrBlank()) {
            TransparentChannelWatermark(
                logoUri = overlay.watermarkLogoUri,
                sizeDp = overlay.watermarkSizeDp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("watermark_overlay"),
            )
        }

        // 3. Exact UEFA Champions League 5-Second Match-Start Intro Overlay (centered)
        match.activeMatchIntro?.let { intro ->
            ChampionsMatchIntroOverlay(
                intro = intro,
                home = match.home,
                away = match.away,
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("ucl_match_intro_overlay"),
            )
        }
    }
}

/**
 * Exact UEFA Champions League Match-Start Card Overlay matching the reference broadcast graphic:
 * - Full-bleed cobalt blue faceted Starball backdrop (`img_ucl_match_intro_bg`) with top cyan-magenta hairline
 * - Top-center stacked white UEFA Champions League emblem (`ic_ucl_full_logo`)
 * - Side-by-side Home & Away large team crests + clean white team names
 * - Bottom-center stadium name
 * - Fluid 5-second entry, subtle living ambient motion, and smooth exit transition.
 */
@Composable
fun ChampionsMatchIntroOverlay(
    intro: MatchIntroBanner,
    home: TeamInfo,
    away: TeamInfo,
    modifier: Modifier = Modifier,
) {
    val cardAlpha = remember(intro.id) { Animatable(0f) }
    val cardScale = remember(intro.id) { Animatable(0.90f) }
    val bgDriftScale = remember(intro.id) { Animatable(1.00f) }
    val uclLogoProgress = remember(intro.id) { Animatable(0f) }
    val crestsProgress = remember(intro.id) { Animatable(0f) }
    val textsProgress = remember(intro.id) { Animatable(0f) }
    val sheenProgress = remember(intro.id) { Animatable(0f) }

    LaunchedEffect(intro.id) {
        // 1. Fluid Entry (0..580ms)
        launch {
            cardAlpha.animateTo(1f, tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        launch {
            cardScale.animateTo(1f, tween(durationMillis = 540, easing = FastOutSlowInEasing))
        }
        launch {
            sheenProgress.animateTo(1f, tween(durationMillis = 680, easing = FastOutSlowInEasing))
        }
        launch {
            delay(80L)
            uclLogoProgress.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        launch {
            delay(150L)
            crestsProgress.animateTo(1f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
        }
        launch {
            delay(250L)
            textsProgress.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
        }
        // Subtle living TV motion during the 5-second display
        launch {
            bgDriftScale.animateTo(1.045f, tween(durationMillis = 4_900, easing = LinearEasing))
        }

        // 2. Hold cleanly until ~4.45s
        delay(4_420L)

        // 3. Fluid Exit (4420ms..5000ms)
        sheenProgress.snapTo(0f)
        launch {
            sheenProgress.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        launch {
            cardScale.animateTo(1.045f, tween(durationMillis = 540, easing = FastOutSlowInEasing))
        }
        cardAlpha.animateTo(0f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        // Exact proportions of the reference card (~1.48 aspect ratio centered cleanly over the pitch)
        val targetH = (maxHeight * 0.80f).coerceIn(190.dp, 460.dp)
        val targetW = minOf(maxWidth * 0.72f, targetH * 1.48f)
        val cardHeight = targetW / 1.48f
        val scaleFactor = (cardHeight / 280.dp).coerceIn(0.65f, 1.65f)
        val slideOffsetPx = with(LocalDensity.current) { (26.dp * scaleFactor).toPx() }

        Box(
            modifier = Modifier
                .width(targetW)
                .height(cardHeight)
                .graphicsLayer {
                    alpha = cardAlpha.value
                    scaleX = cardScale.value
                    scaleY = cardScale.value
                }
                .background(UclStarballBlue)
                .clipToBounds(),
        ) {
            // 1. Exact Champions League royal cobalt faceted starball backdrop with subtle ambient zoom
            Image(
                painter = painterResource(id = R.drawable.img_ucl_match_intro_bg),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = bgDriftScale.value
                        scaleY = bgDriftScale.value
                    },
            )

            // 2. Top-Center Authentic UEFA Champions League Stacked Logo (exact position)
            val uclP = uclLogoProgress.value
            Image(
                painter = painterResource(id = R.drawable.ic_ucl_full_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = cardHeight * 0.085f)
                    .height(cardHeight * 0.275f)
                    .graphicsLayer {
                        alpha = uclP
                        scaleX = 0.88f + 0.12f * uclP
                        scaleY = 0.88f + 0.12f * uclP
                    },
            )

            // 3. Side-by-Side Home & Away Large Crests + Team Names (exact reference geometry)
            val crestP = crestsProgress.value
            val textP = textsProgress.value
            val crestSize = cardHeight * 0.365f
            val nameFontSp = (14.5f * scaleFactor).sp

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(
                        top = cardHeight * 0.21f,
                        start = targetW * 0.07f,
                        end = targetW * 0.07f,
                    ),
            ) {
                // Home Team Column (Left)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = crestP
                            translationX = -(1f - crestP) * slideOffsetPx
                        },
                ) {
                    IntroTeamCrest(
                        team = home,
                        size = crestSize,
                        scaleFactor = scaleFactor,
                    )
                    Spacer(modifier = Modifier.height(cardHeight * 0.075f))
                    Text(
                        text = home.name,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = StudioSansFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = nameFontSp,
                            letterSpacing = (0.2f * scaleFactor).sp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .alpha(textP),
                    )
                }

                // Center gap keeping clear space under the UEFA Champions League logo
                Spacer(modifier = Modifier.width(targetW * 0.075f))

                // Away Team Column (Right)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = crestP
                            translationX = (1f - crestP) * slideOffsetPx
                        },
                ) {
                    IntroTeamCrest(
                        team = away,
                        size = crestSize,
                        scaleFactor = scaleFactor,
                    )
                    Spacer(modifier = Modifier.height(cardHeight * 0.075f))
                    Text(
                        text = away.name,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            fontFamily = StudioSansFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = nameFontSp,
                            letterSpacing = (0.2f * scaleFactor).sp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .alpha(textP),
                    )
                }
            }

            // 4. Bottom-Center Stadium / Venue Name (matching "Etihad Stadium" position)
            if (intro.stadiumName.isNotBlank()) {
                Text(
                    text = intro.stadiumName,
                    color = Color.White.copy(alpha = 0.96f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        fontFamily = StudioSansFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = (13.5f * scaleFactor).sp,
                        letterSpacing = (0.25f * scaleFactor).sp,
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = cardHeight * 0.115f, start = 20.dp, end = 20.dp)
                        .graphicsLayer {
                            alpha = textP
                            translationY = (1f - textP) * 10f
                        },
                )
            }

            // 5. Sleek Champions League light sweep during entry & exit
            val sp = sheenProgress.value
            if (sp > 0.01f && sp < 0.99f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bandW = size.width * 0.55f
                    val startX = -bandW + (size.width + bandW * 1.4f) * sp
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                UclWipeCyan.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.28f),
                                UclWipeMagenta.copy(alpha = 0.18f),
                                Color.Transparent,
                            ),
                            startX = startX,
                            endX = startX + bandW,
                        ),
                        topLeft = Offset.Zero,
                        size = size,
                    )
                }
            }
        }
    }
}

@Composable
private fun IntroTeamCrest(
    team: TeamInfo,
    size: Dp,
    scaleFactor: Float,
) {
    if (!team.logoUri.isNullOrBlank()) {
        AsyncImage(
            model = team.logoUri,
            contentDescription = team.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size),
        )
    } else {
        // Clean two-tone circular badge fallback when user hasn't picked a custom emblem
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.92f)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(team.colorArgb), Color(team.secondaryColorArgb)),
                    ),
                )
                .border(
                    width = (3.dp * scaleFactor).coerceAtLeast(1.5.dp),
                    color = Color.White.copy(alpha = 0.92f),
                    shape = CircleShape,
                ),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size * 0.66f)
                    .clip(CircleShape)
                    .background(UclDeepNavy.copy(alpha = 0.84f)),
            ) {
                Text(
                    text = team.abbreviation.take(3).uppercase(),
                    color = Color.White,
                    style = TextStyle(
                        fontFamily = StudioSansFont,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (20f * scaleFactor).sp,
                        letterSpacing = (1f * scaleFactor).sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Pixel-faithful Champions League broadcast scoreboard scaled crisply in vector space.
 * Features modern broadcast-grade goal animations powered by high-resolution white artwork.
 */
@Composable
fun ChampionsScoreboardGraphic(
    match: MatchState,
    scale: Float = 1.0f,
    modifier: Modifier = Modifier,
) {
    val s = scale.coerceIn(0.70f, 1.50f)
    val barHeight = (36f * s).dp
    val starBoxWidth = (36f * s).dp
    val clockWidth = (76f * s).dp
    val moduleGap = (10f * s).dp
    val stripeWidth = (7f * s).dp
    val teamPanelWidth = (80f * s).dp
    val scoreZoneWidth = (78f * s).dp
    val matchBarWidth = stripeWidth + teamPanelWidth + scoreZoneWidth + teamPanelWidth + stripeWidth

    val activeGoal = match.activeGoalBanner

    // Modern Champions League broadcast goal choreography
    var goalPhase by remember { mutableIntStateOf(PHASE_RESTING) }
    val wipeProgress = remember { Animatable(0f) }
    val emblemFlipDegrees = remember { Animatable(90f) }
    val strikerProgress = remember { Animatable(0f) }
    val chupeteProgress = remember { Animatable(0f) }
    val goalBurstProgress = remember { Animatable(0f) }

    LaunchedEffect(activeGoal?.id) {
        if (activeGoal != null) {
            goalPhase = PHASE_RESTING
            wipeProgress.snapTo(0f)
            emblemFlipDegrees.snapTo(90f)
            strikerProgress.snapTo(0f)
            chupeteProgress.snapTo(0f)
            goalBurstProgress.snapTo(0f)

            // 1. Fast Champions League Magenta->Cyan Entry Wipe + 3D Y-Axis Emblem Flip In
            wipeProgress.animateTo(
                targetValue = 0.50f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            goalPhase = PHASE_STRIKER_SHOT
            val flipJob = launch {
                emblemFlipDegrees.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                )
            }
            wipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            flipJob.join()
            wipeProgress.snapTo(0f)

            // 2. Pro White Broadcast Artwork Stage
            if (activeGoal.isHome) {
                // Home team (Mi equipo): Striker volley into net -> Authentic Chupete Suazo celebration!
                strikerProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 720, easing = LinearEasing),
                )
                goalPhase = PHASE_CHUPETE_CELEBRATION
                chupeteProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 960, easing = LinearEasing),
                )
            } else {
                // Away team (Rival): Striker volley into net ONLY (no celebration)
                strikerProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 900, easing = LinearEasing),
                )
            }

            // 3. Modern Kinetic Flare Reveal of ¡GOOOL!
            goalPhase = PHASE_GOAL_TEXT
            goalBurstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )

            // 4. Clean Hold of ¡GOOOL!
            delay(1_520L)

            // 5. Fast Exit Wipe + 3D Emblem Flip Out
            val flipOutJob = launch {
                emblemFlipDegrees.animateTo(
                    targetValue = -90f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                )
            }
            wipeProgress.snapTo(0f)
            wipeProgress.animateTo(
                targetValue = 0.50f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            flipOutJob.join()
            goalPhase = PHASE_RESTING
            wipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            wipeProgress.snapTo(0f)
        } else {
            goalPhase = PHASE_RESTING
            wipeProgress.snapTo(0f)
            emblemFlipDegrees.snapTo(90f)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(barHeight),
    ) {
        // Left Module: Cobalt Blue Champions Starball Box + Attached Pure White Clock Box
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(barHeight),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(starBoxWidth)
                    .fillMaxHeight()
                    .background(UclStarballBlue),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_ucl_starball),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size((27f * s).dp),
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(clockWidth)
                    .fillMaxHeight()
                    .background(Color.White),
            ) {
                Text(
                    text = match.formattedClock(),
                    color = Color(0xFF0A0A0A),
                    style = TextStyle(
                        fontFamily = StudioSansFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = (18f * s).sp,
                        letterSpacing = (0.3f * s).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.width(moduleGap))

        // Right Module: Main Match Bar (resting scoreboard or in-bar animated goal sequence)
        Box(
            modifier = Modifier
                .width(matchBarWidth)
                .fillMaxHeight()
                .background(UclDeepNavy)
                .clipToBounds(),
        ) {
            if (activeGoal != null && goalPhase != PHASE_RESTING) {
                ChampionsGoalInBarContent(
                    banner = activeGoal,
                    scale = s,
                    stripeWidth = stripeWidth,
                    teamPanelWidth = teamPanelWidth,
                    goalPhase = goalPhase,
                    emblemFlipDegrees = emblemFlipDegrees.value,
                    strikerProgress = strikerProgress.value,
                    chupeteProgress = chupeteProgress.value,
                    goalBurstProgress = goalBurstProgress.value,
                )
            } else {
                // Resting Scoreboard Row: [Home 2-Color Stripe][Home Chevron][0 | 0][Away Chevron][Away 2-Color Stripe]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    TwoToneKitStripe(
                        topColor = Color(match.home.colorArgb),
                        bottomColor = Color(match.home.secondaryColorArgb),
                        width = stripeWidth,
                    )

                    ChevronTeamPanel(
                        abbreviation = match.home.abbreviation,
                        isLeftSide = true,
                        width = teamPanelWidth,
                        scale = s,
                    )

                    // Deep navy center score zone (0 | 0)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .width(scoreZoneWidth)
                            .fillMaxHeight()
                            .background(UclDeepNavy),
                    ) {
                        AnimatedScoreDigit(score = match.home.score, scale = s)
                        Spacer(modifier = Modifier.width((10f * s).dp))
                        Box(
                            modifier = Modifier
                                .width((1.5f * s).dp)
                                .height((20f * s).dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            UclDividerGlow,
                                            UclDividerGlow,
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                        Spacer(modifier = Modifier.width((10f * s).dp))
                        AnimatedScoreDigit(score = match.away.score, scale = s)
                    }

                    ChevronTeamPanel(
                        abbreviation = match.away.abbreviation,
                        isLeftSide = false,
                        width = teamPanelWidth,
                        scale = s,
                    )

                    TwoToneKitStripe(
                        topColor = Color(match.away.colorArgb),
                        bottomColor = Color(match.away.secondaryColorArgb),
                        width = stripeWidth,
                    )
                }
            }

            // Magenta -> Violet -> Blue -> Cyan sweeping wipe overlay during entry & exit transitions
            val wp = wipeProgress.value
            if (wp > 0.001f && wp < 0.999f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bandW = size.width * 1.15f
                    val startX = -bandW + (size.width + bandW) * wp
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                UclWipeMagenta.copy(alpha = 0.0f),
                                UclWipeMagenta,
                                UclWipeViolet,
                                UclWipeBlue,
                                UclWipeCyan,
                                UclWipeCyan.copy(alpha = 0.0f),
                            ),
                            startX = startX,
                            endX = startX + bandW,
                        ),
                        topLeft = Offset.Zero,
                        size = size,
                    )
                }
            }
        }
    }
}

/**
 * Champions League In-Bar Goal Sequence:
 * [2-Color Stripe][Scoring ABBR >] [3D-Flipping Emblem] [Pro White Artwork -> Kinetic ¡GOOOL!]
 * underlined by the signature glowing magenta-to-cyan broadcast highlight bar.
 */
@Composable
private fun ChampionsGoalInBarContent(
    banner: GoalBanner,
    scale: Float,
    stripeWidth: Dp,
    teamPanelWidth: Dp,
    goalPhase: Int,
    emblemFlipDegrees: Float,
    strikerProgress: Float,
    chupeteProgress: Float,
    goalBurstProgress: Float,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("centered_goal_overlay"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize(),
        ) {
            TwoToneKitStripe(
                topColor = Color(banner.accentColorArgb),
                bottomColor = Color(banner.secondaryColorArgb),
                width = stripeWidth,
            )

            ChevronTeamPanel(
                abbreviation = banner.teamAbbr,
                isLeftSide = true,
                width = teamPanelWidth,
                scale = scale,
            )

            // Right goal stage: deep navy -> royal blue gradient + Emblem + Pro Broadcast Motion Stage
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(UclDeepNavy, UclDeepNavy, UclNavyFade, UclRoyalEdge),
                        ),
                    )
                    .padding(start = (6f * scale).dp, end = (8f * scale).dp),
            ) {
                // Scoring team emblem with true 3D perspective Y-axis flip
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((28f * scale).dp)
                        .graphicsLayer {
                            rotationY = emblemFlipDegrees
                            cameraDistance = 10f * density
                            alpha = if (kotlin.math.abs(emblemFlipDegrees) >= 88f) 0f else 1f
                        },
                ) {
                    if (!banner.teamLogoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = banner.teamLogoUri,
                            contentDescription = banner.teamName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size((28f * scale).dp),
                        )
                    } else {
                        FallbackTeamEmblemShield(
                            abbr = banner.teamAbbr,
                            accentColor = Color(banner.accentColorArgb),
                            scale = scale,
                        )
                    }
                }

                Spacer(modifier = Modifier.width((6f * scale).dp))

                // Dynamic Right Stage: Pro White Artwork -> Kinetic Flare ¡GOOOL!
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (goalPhase) {
                        PHASE_STRIKER_SHOT -> {
                            GoalStrikerActionStage(
                                progress = strikerProgress,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        PHASE_CHUPETE_CELEBRATION -> {
                            ChupeteCelebrationStage(
                                progress = chupeteProgress,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        PHASE_GOAL_TEXT -> {
                            val textRevealAlpha = (goalBurstProgress * 1.8f).coerceIn(0f, 1f)
                            val textScale = 0.86f + 0.14f * (goalBurstProgress * 1.4f).coerceIn(0f, 1f)
                            Text(
                                text = stringResource(R.string.banner_goal_title),
                                color = Color.White,
                                style = TextStyle(
                                    fontFamily = StudioSansFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (18f * scale).sp,
                                    letterSpacing = (1.6f * scale).sp,
                                ),
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = textRevealAlpha
                                        scaleX = textScale
                                        scaleY = textScale
                                    },
                            )
                            GoalTextBurstOverlay(
                                progress = goalBurstProgress,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        // Signature glowing magenta -> electric blue -> cyan bottom highlight line
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height((2f * scale).dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(UclWipeMagenta, UclWipeViolet, UclWipeBlue, UclWipeCyan),
                    ),
                ),
        )
    }
}

@Composable
private fun TwoToneKitStripe(
    topColor: Color,
    bottomColor: Color,
    width: Dp,
) {
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(topColor),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(bottomColor),
        )
    }
}

@Composable
private fun ChevronTeamPanel(
    abbreviation: String,
    isLeftSide: Boolean,
    width: Dp,
    scale: Float,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(width)
            .fillMaxHeight(),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val tipDepth = h * 0.32f

            val fillPath = Path().apply {
                if (isLeftSide) {
                    moveTo(0f, 0f)
                    lineTo(w - tipDepth, 0f)
                    lineTo(w, h / 2f)
                    lineTo(w - tipDepth, h)
                    lineTo(0f, h)
                    close()
                } else {
                    moveTo(w, 0f)
                    lineTo(tipDepth, 0f)
                    lineTo(0f, h / 2f)
                    lineTo(tipDepth, h)
                    lineTo(w, h)
                    close()
                }
            }

            val gradientBrush = if (isLeftSide) {
                Brush.horizontalGradient(
                    colors = listOf(UclRoyalEdge, UclRoyalMid, UclNavyFade, UclDeepNavy),
                    startX = 0f,
                    endX = w,
                )
            } else {
                Brush.horizontalGradient(
                    colors = listOf(UclDeepNavy, UclNavyFade, UclRoyalMid, UclRoyalEdge),
                    startX = 0f,
                    endX = w,
                )
            }

            drawPath(path = fillPath, brush = gradientBrush)

            val chevronPath = Path().apply {
                if (isLeftSide) {
                    moveTo(w - tipDepth - 1f, 0f)
                    lineTo(w - 1f, h / 2f)
                    lineTo(w - tipDepth - 1f, h)
                } else {
                    moveTo(tipDepth + 1f, 0f)
                    lineTo(1f, h / 2f)
                    lineTo(tipDepth + 1f, h)
                }
            }
            drawPath(
                path = chevronPath,
                color = UclChevronGlow.copy(alpha = 0.45f),
                style = Stroke(width = (3.2f * scale).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = chevronPath,
                color = UclChevronGlow,
                style = Stroke(width = (1.4f * scale).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        Text(
            text = abbreviation.take(3).uppercase(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.Normal,
                fontSize = (17f * scale).sp,
                letterSpacing = (0.8f * scale).sp,
            ),
            maxLines = 1,
            modifier = Modifier.padding(
                start = if (isLeftSide) (4f * scale).dp else (12f * scale).dp,
                end = if (isLeftSide) (12f * scale).dp else (4f * scale).dp,
            ),
        )
    }
}

@Composable
private fun FallbackTeamEmblemShield(
    abbr: String,
    accentColor: Color,
    scale: Float,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size((26f * scale).dp)
            .clip(
                RoundedCornerShape(
                    topStart = (4f * scale).dp,
                    topEnd = (4f * scale).dp,
                    bottomStart = (12f * scale).dp,
                    bottomEnd = (12f * scale).dp,
                ),
            )
            .background(accentColor),
    ) {
        Text(
            text = abbr.take(3).uppercase(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (9f * scale).sp,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun AnimatedScoreDigit(score: Int, scale: Float) {
    AnimatedContent(
        targetState = score,
        transitionSpec = {
            (slideInVertically { -it / 2 } + fadeIn(tween(150))) togetherWith
                (slideOutVertically { it / 2 } + fadeOut(tween(120)))
        },
        label = "ucl_score_digit",
    ) { value ->
        Text(
            text = value.toString(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.Normal,
                fontSize = (20f * scale).sp,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

/**
 * Icon-only transparent channel watermark pinned Top-Right (zero background, zero text, user-configurable size).
 */
@Composable
private fun TransparentChannelWatermark(
    logoUri: String,
    sizeDp: Float,
    modifier: Modifier = Modifier,
) {
    AsyncImage(
        model = logoUri,
        contentDescription = stringResource(R.string.label_watermark),
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(sizeDp.coerceIn(24f, 96f).dp)
            .alpha(0.94f),
    )
}
