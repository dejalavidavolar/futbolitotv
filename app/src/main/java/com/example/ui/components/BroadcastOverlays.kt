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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GoalBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.StreamConnectionState
import com.example.ui.theme.StudioSansFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Exact Champions League broadcast palette sampled from reference GIF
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
private const val PHASE_KICK_SILHOUETTE = 1
private const val PHASE_CHUPETE_SILHOUETTE = 2
private const val PHASE_GOAL_TEXT = 3

/**
 * Broadcast overlay layer:
 * - Configurable-size Champions League scoreboard pinned Top-Left with exact GIF-paced goal animation
 *   (Home: striker scoring + Chupete Suazo white silhouette + ¡GOOOL!; Away: striker scoring + ¡GOOOL!)
 * - Configurable-size transparent icon-only channel watermark pinned Top-Right (zero background, zero text)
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
    }
}

/**
 * Pixel-faithful Champions League broadcast scoreboard scaled crisply in vector space.
 * Animation speed & phases match the attached 30ms/frame reference GIF (~3.2s away, ~3.7s home).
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

    // Exact GIF-paced choreography state
    var goalPhase by remember { mutableIntStateOf(PHASE_RESTING) }
    val wipeProgress = remember { Animatable(0f) }
    val emblemFlipScaleX = remember { Animatable(0f) }
    val kickProgress = remember { Animatable(0f) }
    val celebrationProgress = remember { Animatable(0f) }
    val goalBurstProgress = remember { Animatable(0f) }

    LaunchedEffect(activeGoal?.id) {
        if (activeGoal != null) {
            goalPhase = PHASE_RESTING
            wipeProgress.snapTo(0f)
            emblemFlipScaleX.snapTo(0f)
            kickProgress.snapTo(0f)
            celebrationProgress.snapTo(0f)
            goalBurstProgress.snapTo(0f)

            // 1. Fast Entry Wipe (f025..f035 -> ~300ms) + 3D Emblem Flip In (f032..f035)
            wipeProgress.animateTo(
                targetValue = 0.50f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            goalPhase = PHASE_KICK_SILHOUETTE
            val flipJob = launch {
                emblemFlipScaleX.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                )
            }
            wipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            )
            flipJob.join()
            wipeProgress.snapTo(0f)

            // 2. White Silhouette Sequence (f035..f062)
            if (activeGoal.isHome) {
                // Home team (Mi equipo): Striker scoring into goal -> Chupete Suazo celebration silhouette!
                kickProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 520, easing = LinearEasing),
                )
                goalPhase = PHASE_CHUPETE_SILHOUETTE
                celebrationProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 680, easing = LinearEasing),
                )
            } else {
                // Away team (Rival): ONLY striker scoring into goal silhouette (no celebration)
                kickProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 760, easing = LinearEasing),
                )
            }

            // 3. Kinetic Puff/Spark Reveal of ¡GOOOL! (f062..f074 -> 340ms)
            goalPhase = PHASE_GOAL_TEXT
            goalBurstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
            )

            // 4. Hold ¡GOOOL! cleanly (f074..f125 -> 1450ms)
            delay(1_450L)

            // 5. Fast Exit Wipe + Emblem Flip Out (f126..f136 -> ~300ms)
            val flipOutJob = launch {
                emblemFlipScaleX.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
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
            emblemFlipScaleX.snapTo(0f)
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
                    emblemFlipScaleX = emblemFlipScaleX.value,
                    kickProgress = kickProgress.value,
                    celebrationProgress = celebrationProgress.value,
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
 * [2-Color Stripe][Scoring ABBR >] [3D-Flipping Emblem] [White Silhouette Action -> Puff Reveal ¡GOOOL!]
 * underlined by the signature glowing magenta-to-cyan broadcast highlight bar.
 */
@Composable
private fun ChampionsGoalInBarContent(
    banner: GoalBanner,
    scale: Float,
    stripeWidth: Dp,
    teamPanelWidth: Dp,
    goalPhase: Int,
    emblemFlipScaleX: Float,
    kickProgress: Float,
    celebrationProgress: Float,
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

            // Right goal stage: deep navy -> royal blue gradient + Emblem + Silhouette/¡GOOOL! stage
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
                    .padding(start = (6f * scale).dp, end = (10f * scale).dp),
            ) {
                // Scoring team emblem with Champions League horizontal Y-axis flip (scaleX)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((28f * scale).dp)
                        .graphicsLayer {
                            scaleX = emblemFlipScaleX.coerceAtLeast(0.01f)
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

                Spacer(modifier = Modifier.width((8f * scale).dp))

                // Dynamic Right Stage: White Silhouettes -> Kinetic Burst ¡GOOOL!
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (goalPhase) {
                        PHASE_KICK_SILHOUETTE -> {
                            GoalKickSilhouetteCanvas(
                                progress = kickProgress,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        PHASE_CHUPETE_SILHOUETTE -> {
                            ChupeteCelebrationSilhouetteCanvas(
                                progress = celebrationProgress,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        PHASE_GOAL_TEXT -> {
                            val textRevealAlpha = (goalBurstProgress * 1.6f).coerceIn(0f, 1f)
                            Text(
                                text = stringResource(R.string.banner_goal_title),
                                color = Color.White,
                                style = TextStyle(
                                    fontFamily = StudioSansFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (18f * scale).sp,
                                    letterSpacing = (1.4f * scale).sp,
                                ),
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(textRevealAlpha),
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
