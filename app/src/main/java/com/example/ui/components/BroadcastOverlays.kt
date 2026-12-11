package com.example.ui.components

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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.LiveEventBanner
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardPosition
import com.example.model.ScoreboardStyle
import com.example.model.StreamConnectionState
import com.example.model.TeamInfo
import com.example.ui.theme.BroadcastDisplayFont
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.TelemetryMonoFont

/**
 * Broadcast graphics layer rendered cleanly over the camera preview.
 * Mirrors the exact scoreboard, channel watermark, sponsor badge, lower-third, and event banners
 * composited into the outgoing YouTube RTMP stream.
 */
@Composable
fun BroadcastOverlayLayer(
    match: MatchState,
    overlay: OverlayConfig,
    connectionState: StreamConnectionState,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        // 1. Live Scoreboard Bug
        if (overlay.showScoreboard) {
            val alignment = when (overlay.position) {
                ScoreboardPosition.TOP_LEFT -> Alignment.TopStart
                ScoreboardPosition.TOP_CENTER -> Alignment.TopCenter
                ScoreboardPosition.BOTTOM_LEFT -> Alignment.BottomStart
                ScoreboardPosition.BOTTOM_CENTER -> Alignment.BottomCenter
            }
            val bottomExtra = if (
                overlay.showLowerThird &&
                (overlay.position == ScoreboardPosition.BOTTOM_LEFT || overlay.position == ScoreboardPosition.BOTTOM_CENTER)
            ) {
                44.dp
            } else {
                0.dp
            }
            Box(
                modifier = Modifier
                    .align(alignment)
                    .padding(bottom = bottomExtra)
                    .testTag("live_scoreboard_overlay"),
            ) {
                ScoreboardGraphic(
                    match = match,
                    style = overlay.style,
                    showFouls = overlay.showFouls,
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

        // 3. Sponsor Badge (Bottom-Right)
        if (overlay.showSponsor && (overlay.sponsorText.isNotBlank() || overlay.sponsorLogoUri != null)) {
            SponsorCornerBadge(
                text = overlay.sponsorText,
                logoUri = overlay.sponsorLogoUri,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .testTag("sponsor_overlay"),
            )
        }

        // 4. Lower-Third Info Bar (Zócalo, Bottom-Left)
        AnimatedVisibility(
            visible = overlay.showLowerThird && overlay.lowerThirdText.isNotBlank(),
            enter = fadeIn(tween(220)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .testTag("lower_third_overlay"),
        ) {
            LowerThirdBar(text = overlay.lowerThirdText)
        }

        // 5. Animated Live Event Banner (Goal / Yellow Card / Red Card / Halftime)
        AnimatedVisibility(
            visible = match.activeBanner != null,
            enter = fadeIn(tween(200)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            ),
            exit = fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (overlay.showLowerThird) 52.dp else 16.dp),
        ) {
            match.activeBanner?.let { banner ->
                BroadcastEventBanner(banner = banner)
            }
        }
    }
}

@Composable
fun ScoreboardGraphic(
    match: MatchState,
    style: ScoreboardStyle,
    showFouls: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = when (style) {
        ScoreboardStyle.MODERN -> RoundedCornerShape(14.dp)
        ScoreboardStyle.MINIMAL -> RoundedCornerShape(999.dp)
        ScoreboardStyle.CLASSIC -> RoundedCornerShape(4.dp)
    }
    val containerColor = when (style) {
        ScoreboardStyle.MODERN -> ObsidianBlack.copy(alpha = 0.86f)
        ScoreboardStyle.MINIMAL -> ObsidianBlack.copy(alpha = 0.78f)
        ScoreboardStyle.CLASSIC -> Color(0xEB0B1320)
    }

    Column(modifier = modifier) {
        Surface(
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            shadowElevation = 6.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(
                    horizontal = if (style == ScoreboardStyle.MINIMAL) 10.dp else 8.dp,
                    vertical = if (style == ScoreboardStyle.MINIMAL) 5.dp else 6.dp,
                ),
            ) {
                // Home team side
                TeamScoreSegment(
                    team = match.home,
                    isHome = true,
                    compact = style == ScoreboardStyle.MINIMAL,
                )

                // Center Clock & Period Pill
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(if (style == ScoreboardStyle.CLASSIC) 3.dp else 8.dp))
                        .background(ObsidianContainer.copy(alpha = 0.95f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    val periodText = if (match.addedMinutes > 0) {
                        "${match.period.shortLabel} +${match.addedMinutes}'"
                    } else {
                        match.period.shortLabel
                    }
                    Text(
                        text = periodText,
                        color = PitchEmerald,
                        fontFamily = TelemetryMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                    )
                    Text(
                        text = match.formattedClock(),
                        color = Color.White,
                        fontFamily = TelemetryMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (style == ScoreboardStyle.MINIMAL) 13.sp else 15.sp,
                        lineHeight = 17.sp,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))

                // Away team side
                TeamScoreSegment(
                    team = match.away,
                    isHome = false,
                    compact = style == ScoreboardStyle.MINIMAL,
                )
            }
        }

        // Optional Fútbol 7 accumulated fouls strip
        if (showFouls) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .padding(top = 4.dp, start = 6.dp, end = 6.dp)
                    .background(ObsidianBlack.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Faltas ${match.home.abbreviation}: ${match.home.fouls}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = "Faltas ${match.away.abbreviation}: ${match.away.fouls}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun TeamScoreSegment(
    team: TeamInfo,
    isHome: Boolean,
    compact: Boolean,
) {
    val accent = Color(team.colorArgb)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (isHome) {
            TeamColorIndicator(accent = accent, logoUri = team.logoUri, compact = compact)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = team.abbreviation.take(3).uppercase(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 16.sp else 18.sp,
                color = Color.White,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = team.score.toString(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 22.sp else 26.sp,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            )
        } else {
            Text(
                text = team.score.toString(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 22.sp else 26.sp,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = team.abbreviation.take(3).uppercase(),
                fontFamily = BroadcastDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 16.sp else 18.sp,
                color = Color.White,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width(6.dp))
            TeamColorIndicator(accent = accent, logoUri = team.logoUri, compact = compact)
        }
    }
}

@Composable
private fun TeamColorIndicator(
    accent: Color,
    logoUri: String?,
    compact: Boolean,
) {
    if (logoUri != null) {
        AsyncImage(
            model = logoUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(if (compact) 20.dp else 24.dp)
                .clip(CircleShape)
                .border(1.5.dp, accent, CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(if (compact) 22.dp else 28.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(accent),
        )
    }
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

@Composable
private fun SponsorCornerBadge(
    text: String,
    logoUri: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBlack.copy(alpha = 0.74f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            if (logoUri != null) {
                AsyncImage(
                    model = logoUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                if (text.isNotBlank()) Spacer(modifier = Modifier.width(6.dp))
            }
            if (text.isNotBlank()) {
                Text(
                    text = text.take(28),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LowerThirdBar(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBlack.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(32.dp)
                    .background(PitchEmerald),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun BroadcastEventBanner(
    banner: LiveEventBanner,
    modifier: Modifier = Modifier,
) {
    val accent = Color(banner.accentColorArgb)
    Surface(
        modifier = modifier.testTag("live_event_banner"),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianBlack.copy(alpha = 0.92f),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.7f)),
        shadowElevation = 10.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = banner.title,
                    fontFamily = BroadcastDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = 0.8.sp,
                    color = accent,
                )
                if (banner.subtitle.isNotBlank()) {
                    Text(
                        text = banner.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
