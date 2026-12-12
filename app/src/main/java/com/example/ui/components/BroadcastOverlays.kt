package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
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
import com.example.model.GraphicsPack
import com.example.model.MatchIntroBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ReplayTransitionEvent
import com.example.model.StreamConnectionState
import com.example.model.TeamInfo
import com.example.ui.theme.StudioSansFont
import kotlinx.coroutines.delay

// Exact 2024-26 UEFA Champions League broadcast palette sampled pixel-for-pixel from reference clips
private val UclStarballRoyal = Color(0xFF0A24EE)
private val UclClockText = Color(0xFF141928)
private val UclScoreCenterNavy = Color(0xFF030564)
private val UclTeamOuterRoyal = Color(0xFF0815CF)
private val UclTeamMidRoyal = Color(0xFF060FB5)
private val UclTeamInnerNavy = Color(0xFF040885)
private val UclGoalBarOuterBlue = Color(0xFF0610BD)
private val UclGoalBarCenterBlue = Color(0xFF0B22E8)
private val UclIntroSheenCyan = Color(0xFF2CE5FF)
private val UclIntroSheenLime = Color(0xFF7AF73C)

private const val GOAL_STAGE_RESTING = 0
private const val GOAL_STAGE_KIT_WIPE = 1
private const val GOAL_STAGE_GOOOL_REVEAL = 2
private const val GOAL_STAGE_GOOOL_ZOOM = 3
private const val GOAL_STAGE_RESTORE_WIPE = 4
private const val GOAL_STAGE_SCORE_ROLL = 5

private val KineticZoomEaseIn = CubicBezierEasing(0.45f, 0.0f, 0.90f, 0.45f)
private val BroadcastWipeEase = CubicBezierEasing(0.22f, 0.0f, 0.25f, 1.0f)

/**
 * Broadcast overlay layer driven by the selected GraphicsPack (currently "Champions"):
 * - Pixel-exact 2024-26 UEFA Champions League scoreboard pinned Top-Left (70% default) with
 *   exact 5-phase broadcast goal animation (kit wipe -> royal blue GOOOL -> kinetic zoom -> restore -> vertical score roll)
 * - Exact semi-transparent italic ESPN broadcast wordmark pinned Top-Right
 * - Official UEFA Champions League 5-second Match Intro Card on clock start
 * - Airy flush bottom-right "REPETICIÓN" broadcast tag during instant goal replays
 * - Exact translucent electric cobalt-blue UEFA Starball with luminous lime/cyan edges replay transition wipe
 */
@Composable
fun BroadcastOverlayLayer(
    match: MatchState,
    overlay: OverlayConfig,
    connectionState: StreamConnectionState,
    replayTransition: ReplayTransitionEvent?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Safe-inset broadcast HUD elements (scoreboard + ESPN logo + centered match intro)
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // Official broadcast-proportional scale derived strictly from viewport height
            val broadcastScale = (maxHeight.value / 390f).coerceIn(0.58f, 1.30f) * 0.70f
            val espnHeight = (24.2f * broadcastScale).dp

            when (overlay.graphicsPack) {
                GraphicsPack.CHAMPIONS -> {
                    // 1. Exact Champions League Scoreboard (Top-Left, fixed official broadcast scale)
                    if (overlay.showScoreboard) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .testTag("live_scoreboard_overlay"),
                        ) {
                            ChampionsScoreboardGraphic(
                                match = match,
                                scale = broadcastScale,
                            )
                        }
                    }

                    // 2. Exact semi-transparent ESPN Broadcast Watermark (Top-Right, proportional to scoreboard)
                    EspnBroadcastWatermark(
                        height = espnHeight,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 3.dp, end = 4.dp)
                            .testTag("espn_watermark_overlay"),
                    )

                    // 3. Official UEFA Champions League 5-Second Match-Start Intro Card (part of Champions style)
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

            // 4. Bottom-Left airy "REPETICIÓN" Broadcast Tag (aligned with Scoreboard, shows Home Emblem on home goals)
            AnimatedVisibility(
                visible = match.isReplayActive,
                enter = slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(170)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 4.dp)
                    .testTag("replay_corner_badge"),
            ) {
                ReplayCornerBadge(
                    homeTeamLogoUri = match.home.logoUri,
                    showHomeEmblem = match.lastReplayIsHomeGoal,
                )
            }
        }

        // 5. Full-Bleed Style-Driven Replay Transition Wipe
        replayTransition?.let { event ->
            when (overlay.graphicsPack) {
                GraphicsPack.CHAMPIONS -> {
                    ChampionsReplayTransitionOverlay(
                        event = event,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("ucl_replay_transition_overlay"),
                    )
                }
            }
        }
    }
}

/**
 * Exact Top-Right ESPN broadcast wordmark matching the reference clips:
 * semi-transparent crisp white horizontal-sliced italic ESPN with ultra-subtle shadow contrast.
 */
@Composable
fun EspnBroadcastWatermark(
    modifier: Modifier = Modifier,
    height: Dp = 17.dp,
) {
    val width = height * 4.0f
    Box(modifier = modifier.size(width = width, height = height)) {
        // Ultra-subtle dark drop shadow so crisp white ESPN reads clearly over bright kits or sky
        Image(
            painter = painterResource(id = R.drawable.ic_espn_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(Color.Black),
            modifier = Modifier
                .fillMaxSize()
                .offset(x = 1.dp, y = 1.dp)
                .alpha(0.22f),
        )
        // Main crisp pure-white broadcast logo
        Image(
            painter = painterResource(id = R.drawable.ic_espn_logo),
            contentDescription = stringResource(R.string.cd_espn_logo),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.90f),
        )
    }
}

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

/**
 * Exact UEFA Champions League Match-Start Card Overlay engineered for locked 60/120fps:
 * Uses a single unified timeline Animatable read strictly inside graphicsLayer & Canvas draw lambdas
 * so ZERO Compose recompositions happen during the entire 5-second animation.
 */
@Composable
fun ChampionsMatchIntroOverlay(
    intro: MatchIntroBanner,
    home: TeamInfo,
    away: TeamInfo,
    modifier: Modifier = Modifier,
) {
    val elapsedMs = remember(intro.id) { Animatable(0f) }

    LaunchedEffect(intro.id) {
        elapsedMs.snapTo(0f)
        elapsedMs.animateTo(
            targetValue = 5_000f,
            animationSpec = tween(durationMillis = 5_000, easing = LinearEasing),
        )
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        val targetH = (maxHeight * 0.80f).coerceIn(190.dp, 460.dp)
        val targetW = minOf(maxWidth * 0.72f, targetH * 1.48f)
        val cardHeight = targetW / 1.48f
        val scaleFactor = (cardHeight / 280.dp).coerceIn(0.65f, 1.65f)
        val slideOffsetPx = with(LocalDensity.current) { (26.dp * scaleFactor).toPx() }
        val stadiumLiftPx = with(LocalDensity.current) { (10.dp * scaleFactor).toPx() }
        val crestSize = cardHeight * 0.365f
        val nameFontSp = (14.5f * scaleFactor).sp

        Box(
            modifier = Modifier
                .width(targetW)
                .height(cardHeight)
                .graphicsLayer {
                    val t = elapsedMs.value
                    val inAlpha = easeOutCubic(t / 460f)
                    val outAlpha = if (t > 4_420f) 1f - easeOutCubic((t - 4_420f) / 520f) else 1f
                    alpha = (inAlpha * outAlpha).coerceIn(0f, 1f)
                    val s = when {
                        t < 520f -> 0.90f + 0.10f * easeOutCubic(t / 520f)
                        t > 4_420f -> 1.0f + 0.045f * easeOutCubic((t - 4_420f) / 540f)
                        else -> 1.0f
                    }
                    scaleX = s
                    scaleY = s
                }
                .background(UclStarballRoyal)
                .clipToBounds(),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_ucl_match_intro_bg),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val drift = 1.00f + 0.045f * (elapsedMs.value / 4_900f).coerceIn(0f, 1f)
                        scaleX = drift
                        scaleY = drift
                    },
            )

            Image(
                painter = painterResource(id = R.drawable.ic_ucl_full_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = cardHeight * 0.085f)
                    .height(cardHeight * 0.275f)
                    .graphicsLayer {
                        val uclP = easeOutCubic((elapsedMs.value - 80f) / 420f)
                        alpha = uclP
                        val s = 0.88f + 0.12f * uclP
                        scaleX = s
                        scaleY = s
                    },
            )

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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val crestP = easeOutCubic((elapsedMs.value - 140f) / 450f)
                            alpha = crestP
                            translationX = -(1f - crestP) * slideOffsetPx
                        },
                ) {
                    IntroTeamCrest(team = home, size = crestSize, scaleFactor = scaleFactor)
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
                            .graphicsLayer {
                                alpha = easeOutCubic((elapsedMs.value - 240f) / 400f)
                            },
                    )
                }

                Spacer(modifier = Modifier.width(targetW * 0.075f))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            val crestP = easeOutCubic((elapsedMs.value - 140f) / 450f)
                            alpha = crestP
                            translationX = (1f - crestP) * slideOffsetPx
                        },
                ) {
                    IntroTeamCrest(team = away, size = crestSize, scaleFactor = scaleFactor)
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
                            .graphicsLayer {
                                alpha = easeOutCubic((elapsedMs.value - 240f) / 400f)
                            },
                    )
                }
            }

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
                            val textP = easeOutCubic((elapsedMs.value - 240f) / 400f)
                            alpha = textP
                            translationY = (1f - textP) * stadiumLiftPx
                        },
                )
            }

            // Broadcast light sheen rendered strictly inside Draw phase (zero recompositions)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = elapsedMs.value
                val sp = when {
                    t < 680f -> easeOutCubic(t / 680f)
                    t in 4_420f..4_940f -> easeOutCubic((t - 4_420f) / 520f)
                    else -> -1f
                }
                if (sp <= 0.01f || sp >= 0.99f) return@Canvas
                val bandW = size.width * 0.55f
                val startX = -bandW + (size.width + bandW * 1.4f) * sp
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            UclIntroSheenCyan.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.28f),
                            UclIntroSheenLime.copy(alpha = 0.18f),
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
                    .background(UclScoreCenterNavy.copy(alpha = 0.88f)),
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
 * Pixel-exact clone of the 2024-26 UEFA Champions League broadcast scoreboard (70% default)
 * with the exact 5-phase broadcast goal animation (only substituting "GOAL" with "GOOOL"):
 * 1. Scoring team's 2-color horizontal kit split expands rapidly across 100% of the match bar
 * 2. Electric royal-blue push-wipe unveils bold condensed italic white "GOOOL"
 * 3. Brief clean hold followed by dramatic kinetic zoom-in slant expansion across the clipped bar
 * 4. Resting scoreboard wipes back in holding the previous score
 * 5. Scoring team's digit performs a crisp vertical slot-machine roll to the new score
 */
@Composable
fun ChampionsScoreboardGraphic(
    match: MatchState,
    scale: Float = 0.70f,
    modifier: Modifier = Modifier,
) {
    val s = scale.coerceIn(0.50f, 1.50f)
    val barHeight = (34f * s).dp
    val starBoxWidth = (34f * s).dp
    val clockWidth = (74f * s).dp
    val moduleGap = (5f * s).dp
    val stripeWidth = (5.2f * s).dp
    val teamPanelWidth = (72f * s).dp
    val scoreZoneWidth = (68f * s).dp
    val matchBarWidth = stripeWidth + teamPanelWidth + scoreZoneWidth + teamPanelWidth + stripeWidth

    val activeGoal = match.activeGoalBanner
    val goalTitle = stringResource(R.string.banner_goal_title)

    var goalStage by remember { mutableIntStateOf(GOAL_STAGE_RESTING) }
    val kitWipeProgress = remember { Animatable(0f) }
    val blueRevealProgress = remember { Animatable(0f) }
    val goalZoomProgress = remember { Animatable(0f) }
    val restoreWipeProgress = remember { Animatable(0f) }
    val scoreRollProgress = remember { Animatable(0f) }

    LaunchedEffect(activeGoal?.id) {
        if (activeGoal != null) {
            kitWipeProgress.snapTo(0f)
            blueRevealProgress.snapTo(0f)
            goalZoomProgress.snapTo(0f)
            restoreWipeProgress.snapTo(0f)
            scoreRollProgress.snapTo(0f)

            // Phase 1: Scoring team's 2-color horizontal kit bar expands rapidly across the match bar (0..420ms)
            goalStage = GOAL_STAGE_KIT_WIPE
            kitWipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = BroadcastWipeEase),
            )
            delay(130L)

            // Phase 2: Electric royal-blue push-wipe sweeps across, revealing bold italic "GOOOL" (410..740ms)
            goalStage = GOAL_STAGE_GOOOL_REVEAL
            blueRevealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = BroadcastWipeEase),
            )

            // Phase 3: Crisp hold + iconic kinetic zoom-in slant expansion of "GOOOL" (740..1580ms)
            goalStage = GOAL_STAGE_GOOOL_ZOOM
            goalZoomProgress.animateTo(
                targetValue = 0.14f,
                animationSpec = tween(durationMillis = 300, easing = LinearEasing),
            )
            goalZoomProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = KineticZoomEaseIn),
            )

            // Phase 4: Resting match bar wipes back in cleanly, still holding previous score (1560..1860ms)
            goalStage = GOAL_STAGE_RESTORE_WIPE
            restoreWipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = BroadcastWipeEase),
            )

            // Phase 5: Brief beat on old score, then crisp vertical slot roll of scoring team's digit (1860..2360ms)
            goalStage = GOAL_STAGE_SCORE_ROLL
            delay(110L)
            scoreRollProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 290, easing = FastOutSlowInEasing),
            )
            delay(100L)
            goalStage = GOAL_STAGE_RESTING
        } else {
            goalStage = GOAL_STAGE_RESTING
            kitWipeProgress.snapTo(0f)
            blueRevealProgress.snapTo(0f)
            goalZoomProgress.snapTo(0f)
            restoreWipeProgress.snapTo(0f)
            scoreRollProgress.snapTo(0f)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.height(barHeight),
    ) {
        // Left Module: Electric Royal-Blue Champions Starball Square + Pure White Clock Box
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(barHeight),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(starBoxWidth)
                    .fillMaxHeight()
                    .background(UclStarballRoyal),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_ucl_starball),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size((24.5f * s).dp),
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
                    color = UclClockText,
                    style = TextStyle(
                        fontFamily = StudioSansFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = (17f * s).sp,
                        letterSpacing = (0.2f * s).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.width(moduleGap))

        // Right Module: Main Match Bar (strictly clipped for crisp UEFA wipes & kinetic GOOOL zoom)
        Box(
            modifier = Modifier
                .width(matchBarWidth)
                .fillMaxHeight()
                .background(UclScoreCenterNavy)
                .clipToBounds(),
        ) {
            // Determine what score each side displays (holds previousScore until Phase 5 vertical roll!)
            val isGoalAnimating = activeGoal != null && goalStage != GOAL_STAGE_RESTING
            val holdOldScore = isGoalAnimating && goalStage < GOAL_STAGE_SCORE_ROLL
            val isRollingScore = isGoalAnimating && goalStage == GOAL_STAGE_SCORE_ROLL

            val homeDisplayScore = if (holdOldScore && activeGoal?.isHome == true) {
                activeGoal.previousScore
            } else {
                match.home.score
            }
            val awayDisplayScore = if (holdOldScore && activeGoal?.isHome == false) {
                activeGoal.previousScore
            } else {
                match.away.score
            }

            // Base Resting Scoreboard Layer (visible at rest, underneath Phase 1 kit wipe, and during Phase 5 roll)
            if (!isGoalAnimating || goalStage == GOAL_STAGE_KIT_WIPE || goalStage == GOAL_STAGE_SCORE_ROLL) {
                ChampionsRestingMatchBar(
                    match = match,
                    homeDisplayScore = homeDisplayScore,
                    awayDisplayScore = awayDisplayScore,
                    homeRollingFrom = if (isRollingScore && activeGoal?.isHome == true) activeGoal.previousScore else null,
                    awayRollingFrom = if (isRollingScore && activeGoal?.isHome == false) activeGoal.previousScore else null,
                    rollProgress = scoreRollProgress.value,
                    stripeWidth = stripeWidth,
                    teamPanelWidth = teamPanelWidth,
                    scoreZoneWidth = scoreZoneWidth,
                    scale = s,
                )
            }

            // Exact UEFA Goal Animation Layers (Phases 1..4)
            if (activeGoal != null && goalStage in GOAL_STAGE_KIT_WIPE..GOAL_STAGE_RESTORE_WIPE) {
                val fromLeft = activeGoal.isHome
                val topKitColor = Color(activeGoal.accentColorArgb)
                val bottomKitColor = Color(activeGoal.secondaryColorArgb)

                // Phase 1 & 2: Horizontal 2-Color Kit Split Wipe (expands 0->1, then gets pushed away by royal blue!)
                if (goalStage == GOAL_STAGE_KIT_WIPE || goalStage == GOAL_STAGE_GOOOL_REVEAL) {
                    val kitFraction = if (goalStage == GOAL_STAGE_KIT_WIPE) kitWipeProgress.value else 1f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("centered_goal_overlay"),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val drawW = w * kitFraction.coerceIn(0f, 1f)
                            val startX = if (fromLeft) 0f else w - drawW
                            drawRect(
                                color = topKitColor,
                                topLeft = Offset(startX, 0f),
                                size = androidx.compose.ui.geometry.Size(drawW, h / 2f),
                            )
                            drawRect(
                                color = bottomKitColor,
                                topLeft = Offset(startX, h / 2f),
                                size = androidx.compose.ui.geometry.Size(drawW, h / 2f),
                            )
                        }
                    }
                }

                // Phase 2, 3 & 4 background: Electric Royal Blue Bar + Bold Condensed Italic "GOOOL" with Kinetic Zoom
                if (goalStage == GOAL_STAGE_GOOOL_REVEAL ||
                    goalStage == GOAL_STAGE_GOOOL_ZOOM ||
                    goalStage == GOAL_STAGE_RESTORE_WIPE
                ) {
                    val revealFraction = if (goalStage == GOAL_STAGE_GOOOL_REVEAL) {
                        blueRevealProgress.value.coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val zoomP = when (goalStage) {
                        GOAL_STAGE_GOOOL_REVEAL -> 0f
                        GOAL_STAGE_GOOOL_ZOOM -> goalZoomProgress.value.coerceIn(0f, 1f)
                        else -> 1f
                    }
                    ChampionsKineticGooolLayer(
                        text = goalTitle,
                        revealFraction = revealFraction,
                        fromLeft = fromLeft,
                        zoomProgress = zoomP,
                        scale = s,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("centered_goal_overlay"),
                    )
                }

                // Phase 4: Clean Horizontal Wipe Back to the Resting Match Bar (holding previousScore)
                if (goalStage == GOAL_STAGE_RESTORE_WIPE) {
                    val rp = restoreWipeProgress.value.coerceIn(0f, 1f)
                    val revealWidth = matchBarWidth * rp
                    Box(
                        modifier = Modifier
                            .align(if (fromLeft) Alignment.CenterStart else Alignment.CenterEnd)
                            .width(revealWidth)
                            .fillMaxHeight()
                            .clipToBounds(),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(if (fromLeft) Alignment.CenterStart else Alignment.CenterEnd)
                                .width(matchBarWidth)
                                .fillMaxHeight(),
                        ) {
                            ChampionsRestingMatchBar(
                                match = match,
                                homeDisplayScore = homeDisplayScore,
                                awayDisplayScore = awayDisplayScore,
                                homeRollingFrom = null,
                                awayRollingFrom = null,
                                rollProgress = 0f,
                                stripeWidth = stripeWidth,
                                teamPanelWidth = teamPanelWidth,
                                scoreZoneWidth = scoreZoneWidth,
                                scale = s,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Exact resting match bar matching `scoreboard_bright.png`:
 * - Thin 2-color vertical kit stripes at far left & far right
 * - Vibrant royal-blue team panels fading softly along a subtle inward curve into the solid deep-navy score zone
 * - NO bright glow outlines and NO vertical divider between home & away scores
 */
@Composable
private fun ChampionsRestingMatchBar(
    match: MatchState,
    homeDisplayScore: Int,
    awayDisplayScore: Int,
    homeRollingFrom: Int?,
    awayRollingFrom: Int?,
    rollProgress: Float,
    stripeWidth: Dp,
    teamPanelWidth: Dp,
    scoreZoneWidth: Dp,
    scale: Float,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxSize()
            .background(UclScoreCenterNavy),
    ) {
        TwoToneKitStripe(
            topColor = Color(match.home.colorArgb),
            bottomColor = Color(match.home.secondaryColorArgb),
            width = stripeWidth,
        )

        ChampionsTeamPanel(
            abbreviation = match.home.abbreviation,
            isLeftSide = true,
            width = teamPanelWidth,
            scale = scale,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .width(scoreZoneWidth)
                .fillMaxHeight()
                .background(UclScoreCenterNavy),
        ) {
            SlotRollScoreDigit(
                currentScore = homeDisplayScore,
                rollingFrom = homeRollingFrom,
                rollProgress = rollProgress,
                scale = scale,
            )
            Spacer(modifier = Modifier.width((20f * scale).dp))
            SlotRollScoreDigit(
                currentScore = awayDisplayScore,
                rollingFrom = awayRollingFrom,
                rollProgress = rollProgress,
                scale = scale,
            )
        }

        ChampionsTeamPanel(
            abbreviation = match.away.abbreviation,
            isLeftSide = false,
            width = teamPanelWidth,
            scale = scale,
        )

        TwoToneKitStripe(
            topColor = Color(match.away.colorArgb),
            bottomColor = Color(match.away.secondaryColorArgb),
            width = stripeWidth,
        )
    }
}

/**
 * Exact UEFA Champions League kinetic "GOOOL" panel (cloning G3 Rows 6-8 frame-by-frame):
 * - Wipes across in rich electric royal blue from the scoring side
 * - Bold, ultra-condensed, strongly slanted italic pure-white "GOOOL"
 * - Smoothly zooms up to ~3.15x horizontally & ~2.75x vertically inside the clipped bar so the slanted
 *   white strokes expand into iconic diagonal white kinetic bars slicing across the royal blue!
 */
@Composable
private fun ChampionsKineticGooolLayer(
    text: String,
    revealFraction: Float,
    fromLeft: Boolean,
    zoomProgress: Float,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSkewX = -0.26f
        }
    }

    Canvas(modifier = modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        val clipW = w * revealFraction.coerceIn(0f, 1f)
        if (clipW <= 0.5f) return@Canvas

        val clipLeft = if (fromLeft) 0f else w - clipW
        val clipRight = clipLeft + clipW

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.clipRect(clipLeft, 0f, clipRight, h)

            // Rich royal-blue broadcast backdrop matching G3 Rows 6-8
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(UclGoalBarOuterBlue, UclGoalBarCenterBlue, UclGoalBarOuterBlue),
                    startX = 0f,
                    endX = w,
                ),
                topLeft = Offset.Zero,
                size = size,
            )

            // Kinetic zoom curve: holds crisp readable "GOOOL" at 1.0x..1.14x, then zooms rapidly into giant slanted bars!
            val zoomScaleX = 0.96f + zoomProgress * 2.25f
            val zoomScaleY = 1.00f + zoomProgress * 1.95f
            val baseFontSizePx = (23f * scale).dp.toPx()

            textPaint.textSize = baseFontSizePx
            textPaint.textScaleX = 0.78f + zoomProgress * 0.14f
            textPaint.letterSpacing = 0.04f + zoomProgress * 0.03f

            native.save()
            native.translate(w / 2f, h / 2f)
            native.scale(zoomScaleX, zoomScaleY)
            val baseline = -(textPaint.descent() + textPaint.ascent()) / 2f
            native.drawText(text, 0f, baseline, textPaint)
            native.restore()

            native.restore()
        }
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
private fun ChampionsTeamPanel(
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
            val curveDepth = h * 0.24f

            // Subtle inward curved arc separating the vibrant royal team zone from the dark-navy center score zone
            val fillPath = Path().apply {
                if (isLeftSide) {
                    moveTo(0f, 0f)
                    lineTo(w - curveDepth, 0f)
                    quadraticTo(w + curveDepth * 0.35f, h / 2f, w - curveDepth, h)
                    lineTo(0f, h)
                    close()
                } else {
                    moveTo(w, 0f)
                    lineTo(curveDepth, 0f)
                    quadraticTo(-curveDepth * 0.35f, h / 2f, curveDepth, h)
                    lineTo(w, h)
                    close()
                }
            }

            val gradientBrush = if (isLeftSide) {
                Brush.horizontalGradient(
                    colors = listOf(UclTeamOuterRoyal, UclTeamMidRoyal, UclTeamInnerNavy),
                    startX = 0f,
                    endX = w,
                )
            } else {
                Brush.horizontalGradient(
                    colors = listOf(UclTeamInnerNavy, UclTeamMidRoyal, UclTeamOuterRoyal),
                    startX = 0f,
                    endX = w,
                )
            }

            drawPath(path = fillPath, brush = gradientBrush)
        }

        Text(
            text = abbreviation.take(3).uppercase(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.Medium,
                fontSize = (16.5f * scale).sp,
                letterSpacing = (0.7f * scale).sp,
            ),
            maxLines = 1,
            modifier = Modifier.padding(
                start = if (isLeftSide) (4f * scale).dp else (10f * scale).dp,
                end = if (isLeftSide) (10f * scale).dp else (4f * scale).dp,
            ),
        )
    }
}

/**
 * Exact vertical slot-machine score digit matching G3 Row 9 Col 1 -> Col 2 -> Col 3:
 * When a team scores, its previous digit rolls cleanly downward out of the bar while
 * the new score rolls in from above.
 */
@Composable
private fun SlotRollScoreDigit(
    currentScore: Int,
    rollingFrom: Int?,
    rollProgress: Float,
    scale: Float,
) {
    val digitStyle = TextStyle(
        fontFamily = StudioSansFont,
        fontWeight = FontWeight.Medium,
        fontSize = (18.5f * scale).sp,
        fontFeatureSettings = "tnum",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width((22f * scale).dp)
            .fillMaxHeight()
            .clipToBounds(),
    ) {
        if (rollingFrom != null) {
            val p = rollProgress.coerceIn(0f, 1f)
            val travelPx = with(LocalDensity.current) { (30f * scale).dp.toPx() }
            // Previous digit rolling downward & fading out
            Text(
                text = rollingFrom.toString(),
                color = Color.White,
                style = digitStyle,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    translationY = p * travelPx
                    alpha = (1f - p * 1.25f).coerceIn(0f, 1f)
                },
            )
            // New score digit rolling in cleanly from above
            Text(
                text = currentScore.toString(),
                color = Color.White,
                style = digitStyle,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    translationY = -(1f - p) * travelPx
                    alpha = (p * 1.35f).coerceIn(0f, 1f)
                },
            )
        } else {
            Text(
                text = currentScore.toString(),
                color = Color.White,
                style = digitStyle,
                maxLines = 1,
            )
        }
    }
}
