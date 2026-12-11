package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BroadcastCyanGlow = Color(0xFF43C8FF)
private val BroadcastElectricBlue = Color(0xFF1D6BFF)
private val BroadcastMagentaAccent = Color(0xFFD63BFF)

/**
 * Broadcast-grade pure-white striker volley & net-impact stage powered by high-res
 * vector-style transparent artwork (`ic_goal_striker_shot.png`) with kinetic left-to-right
 * shot reveal, subtle punch zoom, and luminous top-corner impact flash.
 */
@Composable
fun GoalStrikerActionStage(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)

    // Smooth entry alpha and gentle fade-out at the very end
    val alpha = when {
        p < 0.14f -> (p / 0.14f)
        p > 0.88f -> ((1f - p) / 0.12f)
        else -> 1f
    }.coerceIn(0f, 1f)

    // Progressive horizontal reveal: striker appears first (0..50%), speed trail + net blast sweeps right (12..62%)
    val revealFraction = (0.44f + ((p / 0.56f).coerceIn(0f, 1f)) * 0.56f).coerceIn(0.44f, 1f)

    // Impact punch happens right as the ball reaches the upper corner of the net (p ~ 0.52..0.85)
    val impactT = ((p - 0.48f) / 0.36f).coerceIn(0f, 1f)
    val impactPulse = if (impactT > 0f && impactT < 1f) sin(impactT * PI).toFloat() else 0f

    val zoom = 0.94f + p * 0.08f + impactPulse * 0.04f
    val slideX = (1f - (p / 0.35f).coerceIn(0f, 1f)) * -10f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 1.dp, horizontal = 2.dp),
    ) {
        // Subtle electric broadcast rim glow behind the impact zone
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (impactPulse > 0.01f) {
                val impactCenter = Offset(w * 0.80f, h * 0.28f)
                val glowRadius = h * (0.55f + impactT * 0.45f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = impactPulse * 0.85f),
                            BroadcastCyanGlow.copy(alpha = impactPulse * 0.55f),
                            Color.Transparent,
                        ),
                        center = impactCenter,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = impactCenter,
                )

                // Crisp radial impact glint rays at the top corner of the net
                val rIn = h * 0.12f
                val rOut = h * (0.28f + impactT * 0.22f)
                for (i in 0 until 6) {
                    val angle = (-25.0 + i * 60.0) * PI / 180.0
                    drawLine(
                        color = Color.White.copy(alpha = impactPulse * 0.85f),
                        start = Offset(
                            impactCenter.x + cos(angle).toFloat() * rIn,
                            impactCenter.y + sin(angle).toFloat() * rIn,
                        ),
                        end = Offset(
                            impactCenter.x + cos(angle).toFloat() * rOut,
                            impactCenter.y + sin(angle).toFloat() * rOut,
                        ),
                        strokeWidth = (h * 0.042f).coerceAtLeast(1.2f),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // High-res pro white striker-shooting-into-net silhouette with smooth progressive reveal
        Image(
            painter = painterResource(id = R.drawable.ic_goal_striker_shot),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = alpha
                    scaleX = zoom
                    scaleY = zoom
                    translationX = slideX
                }
                .drawWithContent {
                    clipRect(
                        left = 0f,
                        top = 0f,
                        right = size.width * revealFraction,
                        bottom = size.height,
                    ) {
                        this@drawWithContent.drawContent()
                    }
                },
        )
    }
}

/**
 * Authentic high-fidelity broadcast stencil celebration of Humberto "Chupete" Suazo
 * (`ic_goal_chupete.png` derived directly from the Sueños de Niñez emblem) with sleek
 * Champions League rim radiance, diagonal light-sheen sweep, and subtle twinkling accent stars.
 */
@Composable
fun ChupeteCelebrationStage(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)

    // Smooth broadcast pop-in & gentle fade-out into ¡GOOOL!
    val alpha = when {
        p < 0.16f -> (p / 0.16f)
        p > 0.86f -> ((1f - p) / 0.14f)
        else -> 1f
    }.coerceIn(0f, 1f)

    // Punchy scale-in (0.86 -> 1.03 -> smooth heroic slow push to 1.08)
    val scale = when {
        p < 0.22f -> 0.86f + (p / 0.22f) * 0.17f
        else -> 1.03f + ((p - 0.22f) / 0.78f) * 0.06f
    }

    // Diagonal light sheen sweep across the silhouette between p = 0.22..0.72
    val sheenT = ((p - 0.20f) / 0.52f).coerceIn(0f, 1f)
    val sheenActive = p in 0.20f..0.72f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 1.dp, horizontal = 2.dp),
    ) {
        // Soft Champions League electric cyan-blue radiance & crisp accent stars behind Chupete
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.50f
            val cy = h * 0.52f

            // Subtle ambient broadcast halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BroadcastCyanGlow.copy(alpha = alpha * 0.34f),
                        BroadcastElectricBlue.copy(alpha = alpha * 0.18f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = h * 0.95f,
                ),
                radius = h * 0.95f,
                center = Offset(cx, cy),
            )

            // Subtle twin crisp white stars flanking the celebration (matching the emblem)
            val starTwinkle = (0.72f + 0.28f * sin(p * PI * 3.0).toFloat()) * alpha
            val starRadius = (h * 0.11f).coerceAtLeast(2.5f)
            val miniStarRadius = (h * 0.065f).coerceAtLeast(1.8f)

            drawCrispBroadcastStar(
                center = Offset(w * 0.12f, h * 0.62f),
                outerRadius = starRadius,
                color = Color.White.copy(alpha = starTwinkle * 0.90f),
            )
            drawCrispBroadcastStar(
                center = Offset(w * 0.19f, h * 0.24f),
                outerRadius = miniStarRadius,
                color = BroadcastCyanGlow.copy(alpha = starTwinkle * 0.85f),
            )
            drawCrispBroadcastStar(
                center = Offset(w * 0.88f, h * 0.62f),
                outerRadius = starRadius,
                color = Color.White.copy(alpha = starTwinkle * 0.90f),
            )
            drawCrispBroadcastStar(
                center = Offset(w * 0.81f, h * 0.24f),
                outerRadius = miniStarRadius,
                color = BroadcastCyanGlow.copy(alpha = starTwinkle * 0.85f),
            )
        }

        // Authentic high-resolution Chupete Suazo celebration artwork
        Image(
            painter = painterResource(id = R.drawable.ic_goal_chupete),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = alpha
                    scaleX = scale
                    scaleY = scale
                },
        )

        // Sleek luminous light-glint sweep across the stage
        if (sheenActive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val bandW = size.width * 0.34f
                val startX = -bandW + (size.width + bandW * 2f) * sheenT
                val sheenAlpha = sin(sheenT * PI).toFloat() * 0.38f
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            BroadcastCyanGlow.copy(alpha = sheenAlpha),
                            Color.White.copy(alpha = sheenAlpha * 1.2f),
                            Color.Transparent,
                        ),
                        startX = startX,
                        endX = startX + bandW,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                    blendMode = BlendMode.Screen,
                )
            }
        }
    }
}

/**
 * Modern kinetic broadcast light-sweep & micro-sparkle burst revealing "¡GOOOL!" cleanly.
 */
@Composable
fun GoalTextBurstOverlay(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.01f || p >= 0.99f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val fade = (1f - p).coerceIn(0f, 1f)
        val sweepX = w * (-0.15f + 1.30f * p)
        val bandW = w * 0.45f

        // Sleek horizontal broadcast flare sweep (magenta -> white -> cyan)
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    BroadcastMagentaAccent.copy(alpha = fade * 0.55f),
                    Color.White.copy(alpha = fade * 0.92f),
                    BroadcastCyanGlow.copy(alpha = fade * 0.65f),
                    Color.Transparent,
                ),
                startX = sweepX - bandW / 2f,
                endX = sweepX + bandW / 2f,
            ),
            topLeft = Offset.Zero,
            size = size,
        )

        // Crisp horizontal lens-flare streak through center
        val streakAlpha = sin(p * PI).toFloat() * 0.85f
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = streakAlpha),
                    BroadcastCyanGlow.copy(alpha = streakAlpha * 0.8f),
                    Color.Transparent,
                ),
                startX = sweepX - w * 0.35f,
                endX = sweepX + w * 0.35f,
            ),
            start = Offset(0f, h * 0.50f),
            end = Offset(w, h * 0.50f),
            strokeWidth = (h * 0.07f).coerceAtLeast(1.5f),
        )

        // Delicate scattering white micro-sparks
        val unit = h / 36f
        val dirs = listOf(
            Offset(5f, -9f),
            Offset(11f, -3f),
            Offset(8f, 8f),
            Offset(-5f, 9f),
            Offset(14f, 2f),
            Offset(-7f, -7f),
        )
        dirs.forEachIndexed { idx, dir ->
            val sx = sweepX + dir.x * unit * (0.3f + p * 1.2f)
            val sy = h * 0.50f + dir.y * unit * (0.3f + p * 1.2f)
            val r = (1.5f - (idx % 2) * 0.45f) * unit * fade
            if (r > 0.35f && sx in 0f..w) {
                drawCircle(
                    color = if (idx % 2 == 0) Color.White.copy(alpha = fade * 0.95f) else BroadcastCyanGlow.copy(alpha = fade * 0.9f),
                    radius = r,
                    center = Offset(sx, sy),
                )
            }
        }
    }
}

private fun DrawScope.drawCrispBroadcastStar(
    center: Offset,
    outerRadius: Float,
    color: Color,
) {
    val innerRadius = outerRadius * 0.40f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = (-90.0 + i * 36.0) * PI / 180.0
        val x = center.x + (cos(angle) * r).toFloat()
        val y = center.y + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color)
}
