package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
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

// Exact 2024-26 UEFA Champions League Starball Replay Transition palette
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
}

private class FlatSphericalStar(
    val cx: Float,
    val cy: Float,
    val cz: Float,
    val contourX: FloatArray,
    val contourY: FloatArray,
    val contourZ: FloatArray,
)

/**
 * Exact 3D icosahedral geometry of the UEFA Champions League Starball flattened into
 * primitive FloatArrays (20 vertices/star) for zero-allocation 60/120fps matrix projection.
 */
private object UclStarballGeometry {
    val stars: Array<FlatSphericalStar> by lazy { buildStars() }

    private fun buildStars(): Array<FlatSphericalStar> {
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

        return Array(verts.size) { idx ->
            val center = verts[idx]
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
                    val p = (a * (1f - t) + b * t).normalize()
                    xs[out] = p.x
                    ys[out] = p.y
                    zs[out] = p.z
                    out++
                }
            }
            FlatSphericalStar(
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

/**
 * Silky 60/120fps 3D spherical UEFA Champions League Starball Replay Transition:
 * - Reads progress.value strictly inside Canvas Draw phase (0 Compose recompositions per frame!)
 * - Precomputes one 3x3 rotation matrix per frame (0 per-vertex sin/cos calls)
 * - Pools all Path & sort arrays (0 per-frame geometry allocations)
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

    val stars = remember { UclStarballGeometry.stars }
    val starPaths = remember { Array(12) { Path() } }
    val sphereClip = remember { Path() }
    val drawOrder = remember { IntArray(12) }
    val depths = remember { FloatArray(12) }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = progress.value
            if (p <= 0.005f || p >= 0.995f) return@Canvas

            val scale = if (p < 0.42f) {
                val t = (p / 0.42f).coerceIn(0f, 1f)
                0.46f + 0.72f * (1f - (1f - t) * (1f - t))
            } else {
                val t = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
                1.18f + 3.40f * (t * t)
            }

            val centerXFraction = if (p < 0.35f) {
                0.66f - 0.16f * (p / 0.35f).coerceIn(0f, 1f)
            } else {
                val t = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
                0.50f + 0.24f * (t * t)
            }
            val centerYFraction = if (p < 0.35f) {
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

            // Precompute combined 3x3 rotation matrix R = Rz(roll) * Rx(pitch) * Ry(yaw) once per frame
            val yawRad = ((-16f + 44f * p) * PI / 180.0).toFloat()
            val pitchRad = ((12f - 24f * p) * PI / 180.0).toFloat()
            val rollRad = ((-10f + 32f * p) * PI / 180.0).toFloat()

            val cyA = cos(yawRad)
            val syA = sin(yawRad)
            val cxA = cos(pitchRad)
            val sxA = sin(pitchRad)
            val czA = cos(rollRad)
            val szA = sin(rollRad)

            // Ry -> Rx -> Rz exact composition matching rotateY().rotateX().rotateZ()
            val m00 = czA * cyA + szA * sxA * syA
            val m01 = -szA * cxA
            val m02 = czA * syA - szA * sxA * cyA
            val m10 = szA * cyA - czA * sxA * syA
            val m11 = czA * cxA
            val m12 = szA * syA + czA * sxA * cyA
            val m20 = -cxA * syA
            val m21 = sxA
            val m22 = cxA * cyA

            val cx = size.width * centerXFraction
            val cy = size.height * centerYFraction
            val baseRadius = size.height * 0.56f * scale
            val camDist = 3.10f
            val zHorizon = 1f / camDist
            val apparentRadius = camDist / sqrt(camDist * camDist - 1f)
            val clipRadius = baseRadius * apparentRadius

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

            // Zero-allocation matrix projection & depth sort
            var visibleCount = 0
            for (i in stars.indices) {
                val star = stars[i]
                val rcz = m20 * star.cx + m21 * star.cy + m22 * star.cz
                if (rcz < -0.18f) continue

                val path = starPaths[i]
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
                drawOrder[visibleCount] = i
                depths[visibleCount] = rcz
                visibleCount++
            }

            for (i in 1 until visibleCount) {
                val keyIdx = drawOrder[i]
                val keyZ = depths[i]
                var j = i - 1
                while (j >= 0 && depths[j] > keyZ) {
                    drawOrder[j + 1] = drawOrder[j]
                    depths[j + 1] = depths[j]
                    j--
                }
                drawOrder[j + 1] = keyIdx
                depths[j + 1] = keyZ
            }

            sphereClip.reset()
            sphereClip.addOval(
                Rect(
                    left = cx - clipRadius,
                    top = cy - clipRadius,
                    right = cx + clipRadius,
                    bottom = cy + clipRadius,
                ),
            )

            val specularBrush = Brush.radialGradient(
                colors = listOf(
                    UclStarCyanHighlight.copy(alpha = 0.20f * starballAlpha),
                    Color.Transparent,
                ),
                center = Offset(cx - clipRadius * 0.18f, cy - clipRadius * 0.24f),
                radius = (clipRadius * 0.78f).coerceAtLeast(1f),
            )

            clipPath(sphereClip) {
                val thinStrokePx = (1.65.dp.toPx() * (0.85f + 0.32f * scale.coerceAtMost(2.4f)))
                val auraStrokePx = thinStrokePx * 2.8f
                val auraStroke = Stroke(width = auraStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round)
                val rimStroke = Stroke(width = thinStrokePx, join = StrokeJoin.Round, cap = StrokeCap.Round)

                for (k in 0 until visibleCount) {
                    val starIdx = drawOrder[k]
                    val centerZ = depths[k]
                    val starPath = starPaths[starIdx]

                    drawPath(path = starPath, brush = blueBodyBrush)
                    if (centerZ > 0.22f) {
                        drawPath(path = starPath, brush = specularBrush)
                    }
                    drawPath(path = starPath, brush = rimGlowBrush, style = auraStroke)
                    drawPath(path = starPath, brush = limeCyanRimBrush, style = rimStroke)
                }
            }
        }
    }
}

/**
 * Clean, modern Bottom-Left "REPETICIÓN" broadcast tag harmonized with the Champions aesthetic.
 * When a home-team goal replay plays ([showHomeEmblem] == true and [homeTeamLogoUri] is present),
 * the circular home club emblem joins seamlessly on the left of the translucent frosted-cobalt ribbon.
 */
@Composable
fun ReplayCornerBadge(
    homeTeamLogoUri: String? = null,
    showHomeEmblem: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val hasEmblem = showHomeEmblem && !homeTeamLogoUri.isNullOrBlank()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        if (hasEmblem) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xD6040A4E))
                    .border(
                        width = 1.4.dp,
                        color = Color.White.copy(alpha = 0.90f),
                        shape = CircleShape,
                    )
                    .testTag("replay_home_emblem"),
            ) {
                AsyncImage(
                    model = homeTeamLogoUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.height(26.dp),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val slant = 8.dp.toPx()

                // Sleek left-aligned broadcast ribbon with signature Champions right slant
                val badgePath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w, 0f)
                    lineTo(w - slant, h)
                    lineTo(0f, h)
                    close()
                }

                drawPath(
                    path = badgePath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0x80040C6B),
                            Color(0x880918A8),
                            Color(0x7C06128A),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    ),
                )

                val strokePx = 1.dp.toPx()
                val half = strokePx / 2f
                val borderPath = Path().apply {
                    moveTo(half, half)
                    lineTo(w - half, half)
                    lineTo(w - slant - half, h - half)
                    lineTo(half, h - half)
                    close()
                }
                drawPath(
                    path = borderPath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            UclStarBrightCobalt.copy(alpha = 0.62f),
                            UclStarCyanHighlight.copy(alpha = 0.68f),
                            UclStarNeonLime.copy(alpha = 0.78f),
                        ),
                    ),
                    style = Stroke(width = strokePx, join = StrokeJoin.Miter, cap = StrokeCap.Butt),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 10.dp, end = 15.dp),
            ) {
                // Miniature 5-pointed Champions star icon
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
                    drawPath(path = starPath, color = UclStarNeonLime.copy(alpha = 0.36f))
                    drawPath(
                        path = starPath,
                        color = Color.White.copy(alpha = 0.88f),
                        style = Stroke(width = 0.9.dp.toPx(), join = StrokeJoin.Round),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = stringResource(R.string.badge_replay),
                    color = Color.White.copy(alpha = 0.92f),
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
}
