package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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

// Exact Champions League broadcast palette sampled from reference graphic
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

/**
 * Broadcast overlay layer:
 * - Exact Champions League live scoreboard pinned Top-Left with in-bar goal animation (Emblem + ¡GOOOL!)
 * - Optional transparent icon-only channel watermark pinned Top-Right (zero background, zero text)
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
        // 1. Exact Champions League Scoreboard (always Top-Left)
        if (overlay.showScoreboard) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .testTag("live_scoreboard_overlay"),
            ) {
                ChampionsScoreboardGraphic(match = match)
            }
        }

        // 2. Transparent Icon-Only Channel Watermark (Top-Right, no background, no text)
        if (overlay.showWatermark && !overlay.watermarkLogoUri.isNullOrBlank()) {
            TransparentChannelWatermark(
                logoUri = overlay.watermarkLogoUri,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("watermark_overlay"),
            )
        }
    }
}

/**
 * Pixel-faithful Champions League broadcast scoreboard with exact starball box, white clock box,
 * 2-tone team stripes, glowing chevron team panels, midnight-navy score core, and in-bar Goal animation
 * (magenta-to-cyan wipe -> Team Emblem + ¡GOOOL! -> exit wipe).
 */
@Composable
fun ChampionsScoreboardGraphic(
    match: MatchState,
    modifier: Modifier = Modifier,
) {
    val barHeight = 36.dp
    val starBoxWidth = 36.dp
    val clockWidth = 76.dp
    val moduleGap = 10.dp
    val stripeWidth = 7.dp
    val teamPanelWidth = 80.dp
    val scoreZoneWidth = 78.dp
    val matchBarWidth = stripeWidth + teamPanelWidth + scoreZoneWidth + teamPanelWidth + stripeWidth

    val activeGoal = match.activeGoalBanner

    // Drive smooth entry wipe -> hold (Emblem + ¡GOOOL!) -> exit wipe whenever a goal happens
    val wipeProgress = remember { Animatable(0f) }
    val goalContentAlpha = remember { Animatable(0f) }
    val goalEmblemScale = remember { Animatable(0.72f) }

    LaunchedEffect(activeGoal?.id) {
        if (activeGoal != null) {
            goalContentAlpha.snapTo(0f)
            goalEmblemScale.snapTo(0.72f)
            wipeProgress.snapTo(0f)

            // Entry magenta-violet-cyan wipe across bar (0 -> 1)
            wipeProgress.animateTo(
                targetValue = 0.52f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
            goalContentAlpha.snapTo(1f)
            // Complete wipe sweep out while revealing Emblem + ¡GOOOL!
            wipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            goalEmblemScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )

            // Hold Emblem + ¡GOOOL! cleanly on screen
            delay(3_200L)

            // Exit wipe sweep back to updated score
            wipeProgress.snapTo(0f)
            wipeProgress.animateTo(
                targetValue = 0.52f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            goalContentAlpha.snapTo(0f)
            wipeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
            wipeProgress.snapTo(0f)
        } else {
            wipeProgress.snapTo(0f)
            goalContentAlpha.snapTo(0f)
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
                    modifier = Modifier.size(27.dp),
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
                        fontSize = 18.sp,
                        letterSpacing = 0.3.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.width(moduleGap))

        // Right Module: Main Match Bar (resting scoreboard or in-bar Emblem + ¡GOOOL! state)
        Box(
            modifier = Modifier
                .width(matchBarWidth)
                .fillMaxHeight()
                .background(UclDeepNavy)
                .clipToBounds(),
        ) {
            val showingGoalHold = activeGoal != null && goalContentAlpha.value > 0.5f

            if (showingGoalHold && activeGoal != null) {
                ChampionsGoalInBarContent(
                    banner = activeGoal,
                    stripeWidth = stripeWidth,
                    teamPanelWidth = teamPanelWidth,
                    emblemScale = goalEmblemScale.value,
                )
            } else {
                // Resting Scoreboard Row: [Home Stripe][Home Chevron][0 | 0][Away Chevron][Away Stripe]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Home vertical 2-tone kit stripe (top: team color, bottom: pure white)
                    TwoToneKitStripe(
                        primaryColor = Color(match.home.colorArgb),
                        width = stripeWidth,
                    )

                    // Home chevron gradient panel (>)
                    ChevronTeamPanel(
                        abbreviation = match.home.abbreviation,
                        isLeftSide = true,
                        width = teamPanelWidth,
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
                        AnimatedScoreDigit(score = match.home.score)
                        Spacer(modifier = Modifier.width(10.dp))
                        // Glowing thin royal-blue vertical divider
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .height(20.dp)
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
                        Spacer(modifier = Modifier.width(10.dp))
                        AnimatedScoreDigit(score = match.away.score)
                    }

                    // Away chevron gradient panel (<)
                    ChevronTeamPanel(
                        abbreviation = match.away.abbreviation,
                        isLeftSide = false,
                        width = teamPanelWidth,
                    )

                    // Away vertical 2-tone kit stripe (top: team color, bottom: pure white)
                    TwoToneKitStripe(
                        primaryColor = Color(match.away.colorArgb),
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
 * Exact Champions League Goal Hold inside the match bar:
 * [Scoring Team Stripe][Scoring Team ABBR >] [Scoring Team Emblem   ¡GOOOL!]
 * with the signature glowing magenta-to-cyan bottom underline (no cannon animation).
 */
@Composable
private fun ChampionsGoalInBarContent(
    banner: GoalBanner,
    stripeWidth: Dp,
    teamPanelWidth: Dp,
    emblemScale: Float,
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
                primaryColor = Color(banner.accentColorArgb),
                width = stripeWidth,
            )

            ChevronTeamPanel(
                abbreviation = banner.teamAbbr,
                isLeftSide = true,
                width = teamPanelWidth,
            )

            // Right goal celebration zone: deep navy -> royal blue gradient + Emblem + ¡GOOOL!
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(UclDeepNavy, UclDeepNavy, UclNavyFade, UclRoyalEdge),
                        ),
                    )
                    .padding(start = 6.dp, end = 12.dp),
            ) {
                // Scoring team emblem (transparent PNG crest if configured, or crisp team shield badge)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .scale(emblemScale),
                ) {
                    if (!banner.teamLogoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = banner.teamLogoUri,
                            contentDescription = banner.teamName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        FallbackTeamEmblemShield(
                            abbr = banner.teamAbbr,
                            accentColor = Color(banner.accentColorArgb),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = stringResource(R.string.banner_goal_title),
                    color = Color.White,
                    style = TextStyle(
                        fontFamily = StudioSansFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 1.4.sp,
                    ),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Signature glowing magenta -> electric blue -> cyan bottom highlight line
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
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
    primaryColor: Color,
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
                .background(primaryColor),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.White),
        )
    }
}

@Composable
private fun ChevronTeamPanel(
    abbreviation: String,
    isLeftSide: Boolean,
    width: Dp,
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

            // Crisp glowing electric-blue chevron stroke (> on left, < on right)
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
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = chevronPath,
                color = UclChevronGlow,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        Text(
            text = abbreviation.take(3).uppercase(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.Normal,
                fontSize = 17.sp,
                letterSpacing = 0.8.sp,
            ),
            maxLines = 1,
            modifier = Modifier.padding(
                start = if (isLeftSide) 4.dp else 12.dp,
                end = if (isLeftSide) 12.dp else 4.dp,
            ),
        )
    }
}

@Composable
private fun FallbackTeamEmblemShield(
    abbr: String,
    accentColor: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 12.dp, bottomEnd = 12.dp))
            .background(accentColor),
    ) {
        Text(
            text = abbr.take(3).uppercase(),
            color = Color.White,
            style = TextStyle(
                fontFamily = StudioSansFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 9.sp,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun AnimatedScoreDigit(score: Int) {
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
                fontSize = 20.sp,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

/**
 * Icon-only transparent channel watermark pinned Top-Right (zero background, zero text).
 */
@Composable
private fun TransparentChannelWatermark(
    logoUri: String,
    modifier: Modifier = Modifier,
) {
    AsyncImage(
        model = logoUri,
        contentDescription = stringResource(R.string.label_watermark),
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(46.dp)
            .alpha(0.94f),
    )
}
