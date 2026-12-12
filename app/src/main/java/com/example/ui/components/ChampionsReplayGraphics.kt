package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReplayTransitionEvent
import com.example.ui.theme.StudioSansFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

// Exact 2024-26 UEFA Champions League Starball Replay Transition palette sampled from attached G1 clip
private val UclStarDeepCobalt = Color(0xFF0616C9)
private val UclStarElectricBlue = Color(0xFF0E2CF8)
private val UclStarBrightCobalt = Color(0xFF1A58FF)
private val UclStarCyanHighlight = Color(0xFF2CC8FF)
private val UclStarNeonLime = Color(0xFF7AF53B)
private val UclStarEmeraldEdge = Color(0xFF39E25B)

private val StarballSweepEasing = CubicBezierEasing(0.32f, 0.04f, 0.28f, 1.0f)

private data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )
    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(s: Float): Vec3 = Vec3(x * s, y * s, z * s)
    fun normalize(): Vec3 {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6f)
        return Vec3(x / len, y / len, z / len)
    }

    fun rotateX(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x, y * c - z * s, y * s + z * c)
    }

    fun rotateY(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x * c + z * s, y, -x * s + z * c)
    }

    fun rotateZ(rad: Float): Vec3 {
        val c = cos(rad)
        val s = sin(rad)
        return Vec3(x * c - y * s, x * s + y * c, z)
    }
}

private data class SphericalStar(
    val center: Vec3,
    val contour: List<Vec3>,
)

/**
 * Exact 3D icosahedral geometry of the official UEFA Champions League Starball:
 * 12 curved 5-pointed stars mapped onto a unit sphere whose tips meet tip-to-tip
 * around 20 transparent curved pentagon windows.
 */
private object UclStarballGeometry {
    val stars: List<SphericalStar> by lazy { buildStars() }

    private fun buildStars(): List<SphericalStar> {
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val rawVerts = listOf(
            Vec3(0f, 1f, phi),
            Vec3(0f, -1f, phi),
            Vec3(0f, 1f, -phi),
            Vec3(0f, -1f, -phi),
            Vec3(1f, phi, 0f),
            Vec3(-1f, phi, 0f),
            Vec3(1f, -phi, 0f),
            Vec3(-1f, -phi, 0f),
            Vec3(phi, 0f, 1f),
            Vec3(-phi, 0f, 1f),
            Vec3(phi, 0f, -1f),
            Vec3(-phi, 0f, -1f),
        ).map { it.normalize() }

        val alignX = atan2(1f, phi)
        val verts = rawVerts.map { it.rotateX(alignX) }

        return verts.mapIndexed { idx, center ->
            val neighbors = verts.filterIndexed { j, v -> j != idx && v.dot(center) > 0.40f }
            val ref = if (abs(center.x) < 0.8f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
            val u = center.cross(ref).normalize()
            val v = center.cross(u).normalize()
            val ordered = neighbors.sortedBy { n -> atan2(n.dot(v), n.dot(u)) }

            val keyPoints = ArrayList<Vec3>(10)
            for (k in 0 until 5) {
                val nCurr = ordered[k]
                val nNext = ordered[(k + 1) % 5]
                val tip = (center + nCurr).normalize()
                val faceCenter = (center + nCurr + nNext).normalize()
                val valley = (center * 0.62f + faceCenter * 0.38f).normalize()
                keyPoints.add(tip)
                keyPoints.add(valley)
            }

            val subdivPerEdge = 4
            val contour = ArrayList<Vec3>(10 * subdivPerEdge)
            for (k in 0 until 10) {
                val a = keyPoints[k]
                val b = keyPoints[(k + 1) % 10]
                for (step in 0 until subdivPerEdge) {
                    val t = step.toFloat() / subdivPerEdge.toFloat()
                    contour.add((a * (1f - t) + b * t).normalize())
                }
            }
            SphericalStar(center = center, contour = contour)
        }
    }
}

/**
 * Pixel-exact clone of the attached 2024-26 UEFA Champions League Replay Transition (G1 Frames 29-36):
 * A translucent electric cobalt-blue 3D spherical UEFA Starball with razor-thin luminous
 * neon lime-green & electric cyan contours enters from the upper-right, expands dynamically
 * across the full screen with transparent windows revealing the live feed, and sweeps
 * diagonally past the camera toward the bottom-right right across the Live <-> Replay cut.
 */
@Composable
fun ChampionsReplayTransitionOverlay(
    event: ReplayTransitionEvent,
    modifier: Modifier = Modifier,
) {
    val progress = remember(event.id) { Animatable(0f) }

    LaunchedEffect(event.id) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = event.durationMs.toInt().coerceAtLeast(620),
                easing = StarballSweepEasing,
            ),
        )
    }

    val p = progress.value
    if (p <= 0.005f || p >= 0.995f) return

    val stars = remember { UclStarballGeometry.stars }

    // Exact G1 camera-pass trajectory:
    // Enters from upper-right (p=0..0.28), fills screen centered (p~0.38),
    // then zooms dramatically past camera lens shifting diagonally toward bottom-right (p=0.50..1.0)
    val scale = when {
        p < 0.42f -> {
            val t = (p / 0.42f).coerceIn(0f, 1f)
            0.46f + 0.72f * (1f - (1f - t) * (1f - t))
        }
        else -> {
            val t = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
            1.18f + 3.40f * (t * t)
        }
    }

    // Center drift matching G1: upper-right entry -> center sweep -> diagonal lower-right pass-through
    val centerXFraction = when {
        p < 0.35f -> {
            val t = (p / 0.35f).coerceIn(0f, 1f)
            0.66f - 0.16f * t
        }
        else -> {
            val t = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            0.50f + 0.24f * (t * t)
        }
    }
    val centerYFraction = when {
        p < 0.35f -> {
            val t = (p / 0.35f).coerceIn(0f, 1f)
            0.46f + 0.04f * t
        }
        else -> {
            val t = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
            0.50f + 0.28f * (t * t)
        }
    }

    // Crisp translucent presence matching G1 Frames 29-35 (fast fade-in, solid translucency, crisp exit)
    val starballAlpha = when {
        p < 0.12f -> (p / 0.12f).coerceIn(0f, 1f)
        p <= 0.78f -> 1f
        else -> ((1f - p) / 0.22f).coerceIn(0f, 1f)
    }

    // Smooth 3D rotation matching G1's diagonal star sweep
    val yawRad = ((-16f + 44f * p) * PI / 180.0).toFloat()
    val pitchRad = ((12f - 24f * p) * PI / 180.0).toFloat()
    val rollRad = ((-10f + 32f * p) * PI / 180.0).toFloat()

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * centerXFraction
            val cy = size.height * centerYFraction
            val baseRadius = size.height * 0.56f * scale
            val camDist = 3.10f
            val zHorizon = 1f / camDist
            val apparentRadius = camDist / sqrt(camDist * camDist - 1f)
            val clipRadius = baseRadius * apparentRadius

            // Pure translucent electric cobalt -> royal blue gradient (NO purple/pink — exact match to G1!)
            val gradStart = Offset(cx - clipRadius * 0.85f, cy - clipRadius * 0.55f)
            val gradEnd = Offset(cx + clipRadius * 0.85f, cy + clipRadius * 0.65f)
            val blueBodyBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to UclStarBrightCobalt.copy(alpha = 0.74f * starballAlpha),
                    0.42f to UclStarElectricBlue.copy(alpha = 0.80f * starballAlpha),
                    0.78f to UclStarDeepCobalt.copy(alpha = 0.82f * starballAlpha),
                    1.00f to UclStarElectricBlue.copy(alpha = 0.76f * starballAlpha),
                ),
                start = gradStart,
                end = gradEnd,
            )

            // Signature luminous neon lime-green -> emerald -> electric cyan thin contour brush (exact match to G1!)
            val limeCyanRimBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to UclStarCyanHighlight.copy(alpha = 0.90f * starballAlpha),
                    0.38f to UclStarNeonLime.copy(alpha = 0.96f * starballAlpha),
                    0.72f to UclStarEmeraldEdge.copy(alpha = 0.94f * starballAlpha),
                    1.00f to UclStarNeonLime.copy(alpha = 0.88f * starballAlpha),
                ),
                start = gradStart,
                end = gradEnd,
            )

            val rimGlowBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to UclStarCyanHighlight.copy(alpha = 0.38f * starballAlpha),
                    0.50f to UclStarNeonLime.copy(alpha = 0.44f * starballAlpha),
                    1.00f to UclStarEmeraldEdge.copy(alpha = 0.38f * starballAlpha),
                ),
                start = gradStart,
                end = gradEnd,
            )

            val sphereClip = Path().apply {
                addOval(
                    Rect(
                        left = cx - clipRadius,
                        top = cy - clipRadius,
                        right = cx + clipRadius,
                        bottom = cy + clipRadius,
                    ),
                )
            }

            // Transform & depth-sort visible front-hemisphere stars
            val projectedStars = stars.mapNotNull { star ->
                val rc = star.center.rotateY(yawRad).rotateX(pitchRad).rotateZ(rollRad)
                if (rc.z < -0.18f) return@mapNotNull null
                val path = Path()
                star.contour.forEachIndexed { idx, pt ->
                    val rp = pt.rotateY(yawRad).rotateX(pitchRad).rotateZ(rollRad)
                    val sx: Float
                    val sy: Float
                    if (rp.z >= zHorizon) {
                        val factor = (camDist / (camDist - rp.z)) * baseRadius
                        sx = cx + rp.x * factor
                        sy = cy + rp.y * factor
                    } else {
                        val xyLen = hypot(rp.x, rp.y).coerceAtLeast(1e-5f)
                        val overR = clipRadius * (1.03f + (zHorizon - rp.z) * 0.42f)
                        sx = cx + (rp.x / xyLen) * overR
                        sy = cy + (rp.y / xyLen) * overR
                    }
                    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                }
                path.close()
                rc.z to path
            }.sortedBy { it.first }

            clipPath(sphereClip) {
                val thinStrokePx = (1.65.dp.toPx() * (0.85f + 0.32f * scale.coerceAtMost(2.4f)))
                val auraStrokePx = thinStrokePx * 2.8f

                projectedStars.forEach { (centerZ, starPath) ->
                    // 1. Translucent electric cobalt-royal blue glass body
                    drawPath(
                        path = starPath,
                        brush = blueBodyBrush,
                    )

                    // 2. Subtle cyan-blue specular facet highlight on front-facing stars
                    if (centerZ > 0.22f) {
                        drawPath(
                            path = starPath,
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    UclStarCyanHighlight.copy(alpha = 0.22f * starballAlpha * centerZ),
                                    Color.Transparent,
                                ),
                                center = Offset(cx - clipRadius * 0.18f, cy - clipRadius * 0.24f),
                                radius = clipRadius * 0.78f,
                            ),
                        )
                    }

                    // 3. Soft neon-lime & cyan outer contour glow
                    drawPath(
                        path = starPath,
                        brush = rimGlowBrush,
                        style = Stroke(width = auraStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round),
                    )

                    // 4. Razor-sharp neon lime-green & cyan contour outline (signature G1 detail!)
                    drawPath(
                        path = starPath,
                        brush = limeCyanRimBrush,
                        style = Stroke(width = thinStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

/**
 * Light, airy, unobtrusive flush-right frosted glass "REPETICIÓN" tag harmonized with the
 * 2024-26 electric cobalt-blue & neon-lime/cyan UEFA Champions League aesthetic.
 */
@Composable
fun ReplayCornerBadge(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(25.dp),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val slant = 8.dp.toPx()

            val badgePath = Path().apply {
                moveTo(slant, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }

            // Light airy royal-cobalt frosted glass fill (~46% opacity)
            drawPath(
                path = badgePath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x74040C6B),
                        Color(0x7A0918A8),
                        Color(0x7206128A),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )

            // Delicate translucent neon-lime -> cyan 1dp crystal hairline
            val borderPath = Path().apply {
                moveTo(w, 0.5.dp.toPx())
                lineTo(slant, 0.5.dp.toPx())
                lineTo(0.75.dp.toPx(), h - 0.5.dp.toPx())
                lineTo(w, h - 0.5.dp.toPx())
            }
            drawPath(
                path = borderPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        UclStarNeonLime.copy(alpha = 0.68f),
                        UclStarCyanHighlight.copy(alpha = 0.60f),
                        UclStarBrightCobalt.copy(alpha = 0.55f),
                    ),
                ),
                style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Miter, cap = StrokeCap.Butt),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 10.dp),
        ) {
            // Subtle miniature 5-pointed star outline
            Canvas(modifier = Modifier.size(10.dp)) {
                val rOuter = size.minDimension * 0.48f
                val rInner = rOuter * 0.45f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val starPath = Path().apply {
                    for (i in 0 until 10) {
                        val r = if (i % 2 == 0) rOuter else rInner
                        val angle = (-90.0 + i * 36.0) * PI / 180.0
                        val px = cx + (cos(angle) * r).toFloat()
                        val py = cy + (sin(angle) * r).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                drawPath(
                    path = starPath,
                    color = UclStarNeonLime.copy(alpha = 0.34f),
                )
                drawPath(
                    path = starPath,
                    color = Color.White.copy(alpha = 0.84f),
                    style = Stroke(width = 0.9.dp.toPx(), join = StrokeJoin.Round),
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Text(
                text = stringResource(R.string.badge_replay),
                color = Color.White.copy(alpha = 0.88f),
                style = TextStyle(
                    fontFamily = StudioSansFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    letterSpacing = 1.5.sp,
                ),
                maxLines = 1,
            )
        }
    }
}
