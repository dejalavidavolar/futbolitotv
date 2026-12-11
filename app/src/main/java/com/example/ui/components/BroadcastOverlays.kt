package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GoalBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardStyle
import com.example.model.StreamConnectionState
import com.example.model.TeamInfo
import com.example.ui.theme.BroadcastDisplayFont
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.TelemetryMonoFont

/**
 * Clean broadcast overlay layer:
 * - Scoreboard always pinned Top-Left in one of 6 sports TV broadcast styles
 * - Optional Channel Watermark pinned Top-Right
 * - Automatic Centered Goal Banner whenever a team scores
 */
@Composable
fun BroadcastOverlayLayer(
    match: MatchState,
    overlay: OverlayConfig,
    connectionState: StreamConnectionState,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        // 1. Live TV Scoreboard (always Top-Left)
        if (overlay.showScoreboard) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .testTag("live_scoreboard_overlay"),
            ) {
                ScoreboardGraphic(
                    match = match,
                    style = overlay.style,
                )
            }
        }

        // 2. Channel Watermark (Top-Right)
        if (overlay.showWatermark && (overlay.watermarkText.isNotBlank() || overlay.watermarkLogoUri != null)) {
            ChannelWatermarkBadge(
                text = overlay.watermarkText,
                logoUri = overlay.watermarkLogoUri,
                isLive = connectionState is StreamConnectionState.Live,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("watermark_overlay"),
            )
        }

        // 3. Automatic Centered Goal Overlay
        AnimatedVisibility(
            visible = match.activeGoalBanner != null,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.78f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ),
            exit = fadeOut(tween(260)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            match.activeGoalBanner?.let { banner ->
                CenteredGoalOverlay(banner = banner)
            }
        }
    }
}

@Composable
fun ScoreboardGraphic(
    match: MatchState,
    style: ScoreboardStyle,
    modifier: Modifier = Modifier,
) {
    when (style) {
        ScoreboardStyle.TNT_SPORTS -> TntSportsScoreboard(match, modifier)
        ScoreboardStyle.ESPN -> EspnScoreboard(match, modifier)
        ScoreboardStyle.FOX_SPORTS -> FoxSportsScoreboard(match, modifier)
        ScoreboardStyle.LALIGA -> LaLigaScoreboard(match, modifier)
        ScoreboardStyle.PREMIER_LEAGUE -> PremierLeagueScoreboard(match, modifier)
        ScoreboardStyle.SERIE_A -> SerieAScoreboard(match, modifier)
    }
}

// 1. TNT Sports style: Deep midnight navy + vibrant cyan/magenta accent bar + sleek crisp score & clock plate
@Composable
private fun TntSportsScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xEC0A1022),
        border = BorderStroke(1.dp, Color(0xFF00D4FF).copy(alpha = 0.45f)),
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(38.dp)) {
            // Signature cyan-to-magenta broadcast edge strip
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(38.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF00D4FF), Color(0xFF8B5CF6), Color(0xFFFF1E6E)),
                        ),
                    ),
            )
            // Home team
            TeamBadgeAndAbbr(team = match.home, textColor = Color.White, isHome = true)
            // Score block
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color(0xFF162040))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                AnimatedScoreDigit(score = match.home.score, color = Color(0xFF00E5FF))
                Text(
                    text = "-",
                    color = Color.White.copy(alpha = 0.55f),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                AnimatedScoreDigit(score = match.away.score, color = Color(0xFF00E5FF))
            }
            // Away team
            TeamBadgeAndAbbr(team = match.away, textColor = Color.White, isHome = false)
            // Clock capsule
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(38.dp)
                    .background(Color(0xFFF1F5F9))
                    .padding(horizontal = 10.dp),
            ) {
                ClockDigits(text = match.formattedClock(), color = Color(0xFF0A1022))
            }
        }
    }
}

// 2. ESPN style: Matte carbon dark plates, bold white score box, signature crimson-red clock module
@Composable
private fun EspnScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(3.dp),
        color = Color(0xF015171C),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            // Home strip + abbr + score
            Box(modifier = Modifier.width(5.dp).height(36.dp).background(Color(match.home.colorArgb)))
            TeamBadgeAndAbbr(team = match.home, textColor = Color.White, isHome = true, showColorStrip = false)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF282C34))
                    .padding(horizontal = 9.dp),
            ) {
                AnimatedScoreDigit(score = match.home.score, color = Color.White)
            }
            // Hairline separator
            Box(modifier = Modifier.width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.25f)))
            // Away score + abbr + strip
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF282C34))
                    .padding(horizontal = 9.dp),
            ) {
                AnimatedScoreDigit(score = match.away.score, color = Color.White)
            }
            TeamBadgeAndAbbr(team = match.away, textColor = Color.White, isHome = false, showColorStrip = false)
            Box(modifier = Modifier.width(5.dp).height(36.dp).background(Color(match.away.colorArgb)))
            // Signature ESPN Crimson clock plate
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFFD61920))
                    .padding(horizontal = 10.dp),
            ) {
                ClockDigits(text = match.formattedClock(), color = Color.White)
            }
        }
    }
}

// 3. Fox Sports style: Deep broadcast navy, heavy gold accent bar, high-contrast black score core
@Composable
private fun FoxSportsScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = Color(0xF2081B36),
        border = BorderStroke(1.dp, Color(0xFFFFB703).copy(alpha = 0.55f)),
        shadowElevation = 6.dp,
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(34.dp)) {
                // Gold-accented clock block on left
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .background(Color(0xFF041022))
                        .padding(horizontal = 10.dp),
                ) {
                    ClockDigits(text = match.formattedClock(), color = Color(0xFFFFC300))
                }
                Box(modifier = Modifier.width(2.dp).height(34.dp).background(Color(0xFFFFB703)))
                TeamBadgeAndAbbr(team = match.home, textColor = Color.White, isHome = true)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .background(Color(0xFF020710))
                        .padding(horizontal = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedScoreDigit(score = match.home.score, color = Color.White)
                        Text(
                            text = ":",
                            color = Color(0xFFFFB703),
                            fontFamily = BroadcastDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(horizontal = 3.dp),
                        )
                        AnimatedScoreDigit(score = match.away.score, color = Color.White)
                    }
                }
                TeamBadgeAndAbbr(team = match.away, textColor = Color.White, isHome = false)
            }
            // Signature Fox gold base underline
            Box(
                modifier = Modifier
                    .height(3.dp)
                    .width(260.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFFFFB703), Color(0xFF1D4ED8), Color(0xFFFFB703)),
                        ),
                    ),
            )
        }
    }
}

// 4. LaLiga style: Iconic coral-red (#FF4B44) clock pill + crisp pure white team blocks + graphite score box
@Composable
private fun LaLigaScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFAFFFFFF),
        border = BorderStroke(1.dp, Color(0x22000000)),
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            // Coral-red signature LaLiga clock block
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFFFF4B44))
                    .padding(horizontal = 10.dp),
            ) {
                ClockDigits(text = match.formattedClock(), color = Color.White)
            }
            TeamBadgeAndAbbr(team = match.home, textColor = Color(0xFF141418), isHome = true)
            // Graphite score core
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF18181D))
                    .padding(horizontal = 10.dp),
            ) {
                AnimatedScoreDigit(score = match.home.score, color = Color.White)
                Text(
                    text = "-",
                    color = Color(0xFFFF4B44),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                AnimatedScoreDigit(score = match.away.score, color = Color.White)
            }
            TeamBadgeAndAbbr(team = match.away, textColor = Color(0xFF141418), isHome = false)
        }
    }
}

// 5. Premier League style: Pure white team plates with #37003C royal purple text, purple score core, #00FF85 neon green clock
@Composable
private fun PremierLeagueScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFAFFFFFF),
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            TeamBadgeAndAbbr(team = match.home, textColor = Color(0xFF37003C), isHome = true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF37003C))
                    .padding(horizontal = 10.dp),
            ) {
                AnimatedScoreDigit(score = match.home.score, color = Color.White)
                Text(
                    text = "-",
                    color = Color(0xFF00FF85),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                AnimatedScoreDigit(score = match.away.score, color = Color.White)
            }
            TeamBadgeAndAbbr(team = match.away, textColor = Color(0xFF37003C), isHome = false)
            // Iconic Premier League neon-mint clock block
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF00FF85))
                    .padding(horizontal = 10.dp),
            ) {
                ClockDigits(text = match.formattedClock(), color = Color(0xFF37003C))
            }
        }
    }
}

// 6. Serie A (Calcio) style: Azzurro royal blue gradient bar + crisp white score plate + deep navy clock with cyan digits
@Composable
private fun SerieAScoreboard(match: MatchState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.55f)),
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(36.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xF0002B7F), Color(0xF00050C8), Color(0xF0002B7F)),
                    ),
                ),
        ) {
            // Subtle Calcio electric cyan accent bar
            Box(modifier = Modifier.width(4.dp).height(36.dp).background(Color(0xFF00D4FF)))
            TeamBadgeAndAbbr(team = match.home, textColor = Color.White, isHome = true)
            // Crisp white score box with royal blue digits
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color.White)
                    .padding(horizontal = 10.dp),
            ) {
                AnimatedScoreDigit(score = match.home.score, color = Color(0xFF002B7F))
                Text(
                    text = "-",
                    color = Color(0xFF00A8E8),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                AnimatedScoreDigit(score = match.away.score, color = Color(0xFF002B7F))
            }
            TeamBadgeAndAbbr(team = match.away, textColor = Color.White, isHome = false)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .background(Color(0xFF071633))
                    .padding(horizontal = 10.dp),
            ) {
                ClockDigits(text = match.formattedClock(), color = Color(0xFF38BDF8))
            }
        }
    }
}

@Composable
private fun TeamBadgeAndAbbr(
    team: TeamInfo,
    textColor: Color,
    isHome: Boolean,
    showColorStrip: Boolean = true,
) {
    val accent = Color(team.colorArgb)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        if (isHome) {
            if (team.logoUri != null) {
                TeamCrest(uri = team.logoUri, accent = accent, size = 20.dp)
                Spacer(modifier = Modifier.width(6.dp))
            } else if (showColorStrip) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = team.abbreviation.take(3).uppercase(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                letterSpacing = 0.5.sp,
                color = textColor,
                maxLines = 1,
            )
        } else {
            Text(
                text = team.abbreviation.take(3).uppercase(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                letterSpacing = 0.5.sp,
                color = textColor,
                maxLines = 1,
            )
            if (team.logoUri != null) {
                Spacer(modifier = Modifier.width(6.dp))
                TeamCrest(uri = team.logoUri, accent = accent, size = 20.dp)
            } else if (showColorStrip) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
            }
        }
    }
}

@Composable
private fun TeamCrest(uri: String, accent: Color, size: Dp) {
    AsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .border(1.5.dp, accent, CircleShape),
    )
}

@Composable
private fun AnimatedScoreDigit(score: Int, color: Color) {
    AnimatedContent(
        targetState = score,
        transitionSpec = {
            (slideInVertically { -it / 2 } + fadeIn(tween(150))) togetherWith
                (slideOutVertically { it / 2 } + fadeOut(tween(120)))
        },
        label = "score_digit_anim",
    ) { value ->
        Text(
            text = value.toString(),
            fontFamily = BroadcastDisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 23.sp,
            color = color,
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun ClockDigits(text: String, color: Color) {
    Text(
        text = text,
        fontFamily = TelemetryMonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        color = color,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun ChannelWatermarkBadge(
    text: String,
    logoUri: String?,
    isLive: Boolean,
    modifier: Modifier = Modifier,
) {
    val pulseTransition = rememberInfiniteTransition(label = "live_dot_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isLive) 0.25f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot_alpha",
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = ObsidianBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            if (logoUri != null) {
                AsyncImage(
                    model = logoUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape),
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(dotAlpha)
                        .clip(CircleShape)
                        .background(if (isLive) LiveCrimson else PitchEmerald),
                )
                Spacer(modifier = Modifier.width(7.dp))
            }
            if (text.isNotBlank()) {
                Text(
                    text = text.uppercase().take(20),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 1.sp,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Dramatic centered TV broadcast goal graphic triggered automatically when a goal is added.
 */
@Composable
private fun CenteredGoalOverlay(
    banner: GoalBanner,
    modifier: Modifier = Modifier,
) {
    val accent = Color(banner.accentColorArgb)
    Surface(
        modifier = modifier.testTag("centered_goal_overlay"),
        shape = RoundedCornerShape(20.dp),
        color = ObsidianBlack.copy(alpha = 0.92f),
        border = BorderStroke(2.dp, accent),
        shadowElevation = 18.dp,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 36.dp, vertical = 18.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.banner_goal_title),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 42.sp,
                letterSpacing = 2.sp,
                color = accent,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (banner.teamLogoUri != null) {
                    TeamCrest(uri = banner.teamLogoUri, accent = accent, size = 26.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = banner.teamName.uppercase(),
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = 1.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = banner.scoreLine,
                    fontFamily = TelemetryMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }
        }
    }
}
